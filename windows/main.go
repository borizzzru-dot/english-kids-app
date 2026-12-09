// English Kids: локальный сервер + окно браузера в режиме приложения.
package main

import (
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

//go:embed index.html
var page []byte

const defaultAddr = "127.0.0.1:47821"

var yandexURL = "https://tts.api.cloud.yandex.net/speech/v1/tts:synthesize"

// голос -> амплуа (пусто = без амплуа)
var voices = map[string]string{"marina": "friendly", "jane": "good", "omazh": "neutral", "filipp": "", "ermil": "good", "zahar": "good"}

type app struct {
	dir  string
	host string
	mu   sync.Mutex // файлы
	tmu  sync.Mutex // таймер
	quit *time.Timer
	lib  *library
}

const (
	idleLimit = 10 * time.Minute // окно не отвечает
	byeLimit  = 70 * time.Second // окно закрыто
)

func (a *app) alive(d time.Duration) {
	a.tmu.Lock()
	defer a.tmu.Unlock()
	if a.quit != nil {
		a.quit.Reset(d)
	}
}

func writeFile(path string, data []byte) error {
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, data, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, path)
}

func (a *app) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /{$}", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.Write(page)
	})
	// sendBeacon не умеет ставить заголовки, поэтому проверяется Origin
	mux.HandleFunc("POST /api/bye", func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Origin") != "http://"+a.host {
			http.Error(w, "forbidden", http.StatusForbidden)
			return
		}
		a.alive(byeLimit)
	})
	api := func(pattern string, h http.HandlerFunc) {
		mux.HandleFunc(pattern, func(w http.ResponseWriter, r *http.Request) {
			if r.Header.Get("X-EK") != "1" {
				http.Error(w, "forbidden", http.StatusForbidden)
				return
			}
			if r.URL.Path != "/api/packs" { // у пакетов свой предел
				r.Body = http.MaxBytesReader(w, r.Body, 1<<20)
			}
			h(w, r)
		})
	}
	api("POST /api/openurl", func(w http.ResponseWriter, r *http.Request) {
		var in struct {
			URL string `json:"url"`
		}
		if json.NewDecoder(r.Body).Decode(&in) != nil || !strings.HasPrefix(in.URL, "https://github.com/borizzzru-dot/english-kids-app/") {
			http.Error(w, "bad url", http.StatusBadRequest)
			return
		}
		if err := openURL(in.URL); err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
		}
	})
	api("POST /api/update/download", func(w http.ResponseWriter, r *http.Request) {
		var in struct {
			URL string `json:"url"`
		}
		if json.NewDecoder(r.Body).Decode(&in) != nil || !strings.HasPrefix(in.URL, "https://github.com/borizzzru-dot/english-kids-app/releases/download/") {
			http.Error(w, "bad url", http.StatusBadRequest)
			return
		}
		path, err := downloadUpdate(in.URL)
		if err != nil {
			http.Error(w, err.Error(), http.StatusBadGateway)
			return
		}
		showInFolder(path)
		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(map[string]string{"path": path})
	})
	api("GET /api/hello", func(w http.ResponseWriter, r *http.Request) { io.WriteString(w, "EnglishKids") })
	api("POST /api/ping", func(w http.ResponseWriter, r *http.Request) { a.alive(idleLimit) })
	api("GET /api/state", func(w http.ResponseWriter, r *http.Request) {
		a.mu.Lock()
		defer a.mu.Unlock()
		data, err := os.ReadFile(filepath.Join(a.dir, "state.json"))
		if err != nil || !json.Valid(data) {
			data = []byte("{}")
		}
		w.Header().Set("Content-Type", "application/json")
		w.Write(data)
	})
	api("POST /api/state", func(w http.ResponseWriter, r *http.Request) {
		data, err := io.ReadAll(r.Body)
		if err != nil || !json.Valid(data) {
			http.Error(w, "bad json", http.StatusBadRequest)
			return
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		if err := writeFile(filepath.Join(a.dir, "state.json"), data); err != nil {
			http.Error(w, "не удалось сохранить", http.StatusInternalServerError)
		}
	})
	api("GET /api/yandex", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(map[string]bool{"configured": a.key() != ""})
	})
	api("POST /api/yandex", func(w http.ResponseWriter, r *http.Request) {
		var in struct{ Key string }
		if json.NewDecoder(r.Body).Decode(&in) != nil {
			http.Error(w, "bad json", http.StatusBadRequest)
			return
		}
		k := strings.TrimSpace(in.Key)
		if len(k) > 200 || strings.ContainsAny(k, " \r\n\t") {
			http.Error(w, "Это не похоже на API-ключ", http.StatusBadRequest)
			return
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		path := filepath.Join(a.dir, "yandex.key")
		var err error
		if k == "" {
			if err = os.Remove(path); os.IsNotExist(err) {
				err = nil
			}
		} else {
			err = writeFile(path, []byte(k))
		}
		if err != nil {
			http.Error(w, "Не удалось сохранить ключ", http.StatusInternalServerError)
		}
	})
	api("POST /api/tts", a.tts)
	api("GET /api/clip", a.clip)
	api("GET /api/voices", a.listVoices)
	api("POST /api/voices", a.installVoice)
	api("DELETE /api/voices", a.deleteVoice)
	api("GET /api/packs", a.listPacks)
	api("POST /api/packs", a.addPack)
	api("DELETE /api/packs", a.deletePack)
	api("POST /api/open-voice-settings", func(w http.ResponseWriter, r *http.Request) {
		if err := openVoiceSettings(); err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
		}
	})
	api("POST /api/install-voices", func(w http.ResponseWriter, r *http.Request) {
		if err := installVoices(); err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
		}
	})
	// защита от DNS rebinding: принимаем только свой адрес
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Host != a.host {
			http.Error(w, "forbidden", http.StatusForbidden)
			return
		}
		mux.ServeHTTP(w, r)
	})
}

func (a *app) key() string {
	a.mu.Lock()
	defer a.mu.Unlock()
	b, _ := os.ReadFile(filepath.Join(a.dir, "yandex.key"))
	return strings.TrimSpace(string(b))
}

func (a *app) tts(w http.ResponseWriter, r *http.Request) {
	var in struct{ Text, Voice string }
	if json.NewDecoder(r.Body).Decode(&in) != nil || in.Text == "" || len([]rune(in.Text)) > 300 {
		http.Error(w, "неверный запрос", http.StatusBadRequest)
		return
	}
	role, ok := voices[in.Voice]
	if !ok {
		in.Voice, role = "marina", voices["marina"]
	}
	sum := sha256.Sum256([]byte(in.Voice + "|" + role + "|" + in.Text))
	cache := filepath.Join(a.dir, "tts", hex.EncodeToString(sum[:])+".mp3")
	if data, err := os.ReadFile(cache); err == nil && len(data) > 0 {
		w.Header().Set("Content-Type", "audio/mpeg")
		w.Write(data)
		return
	}
	key := a.key()
	if key == "" {
		http.Error(w, "API-ключ не задан", http.StatusPreconditionFailed)
		return
	}
	form := url.Values{"text": {in.Text}, "lang": {"ru-RU"}, "voice": {in.Voice}, "format": {"mp3"}}
	if role != "" {
		form.Set("emotion", role)
	}
	req, err := http.NewRequest("POST", yandexURL, strings.NewReader(form.Encode()))
	if err != nil {
		http.Error(w, "ошибка запроса", http.StatusInternalServerError)
		return
	}
	req.Header.Set("Authorization", "Api-Key "+key)
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	resp, err := (&http.Client{Timeout: 7 * time.Second}).Do(req)
	if err != nil {
		http.Error(w, "нет связи с Яндексом", http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 5<<20))
	if err != nil || resp.StatusCode != http.StatusOK || len(data) == 0 {
		msg := "Яндекс ответил: " + resp.Status
		if resp.StatusCode == 401 || resp.StatusCode == 403 {
			msg += " (проверьте ключ и роль сервисного аккаунта)"
		}
		http.Error(w, msg, http.StatusBadGateway)
		return
	}
	if os.MkdirAll(filepath.Dir(cache), 0o700) == nil {
		writeFile(cache, data)
	}
	w.Header().Set("Content-Type", "audio/mpeg")
	w.Write(data)
}

func isOurs(addr string) bool {
	req, _ := http.NewRequest("GET", "http://"+addr+"/api/hello", nil)
	req.Header.Set("X-EK", "1")
	resp, err := (&http.Client{Timeout: 2 * time.Second}).Do(req)
	if err != nil {
		return false
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(io.LimitReader(resp.Body, 64))
	return string(b) == "EnglishKids"
}

func main() {
	noWindow := os.Getenv("EK_NO_WINDOW") != ""
	base, err := os.UserConfigDir()
	if err != nil {
		fatal("Не найдена папка настроек: " + err.Error())
	}
	dir := filepath.Join(base, "EnglishKids")
	if err := os.MkdirAll(dir, 0o700); err != nil {
		fatal("Не удалось создать папку: " + err.Error())
	}
	ln, err := net.Listen("tcp", defaultAddr)
	if err != nil {
		if isOurs(defaultAddr) { // уже запущена — просто открываем ещё окно
			openWindow("http://" + defaultAddr + "/")
			return
		}
		if ln, err = net.Listen("tcp", "127.0.0.1:0"); err != nil {
			fatal("Не удалось запустить программу: " + err.Error())
		}
	}
	a := &app{dir: dir, host: ln.Addr().String(), lib: newLibrary(dir)}
	a.quit = time.AfterFunc(idleLimit, func() { os.Exit(0) })
	if !noWindow {
		if err := openWindow("http://" + a.host + "/"); err != nil {
			fatal("Не удалось открыть окно. Установите Microsoft Edge или Google Chrome.\n" + err.Error())
		}
	}
	if err := http.Serve(ln, a.handler()); err != nil {
		fatal(err.Error())
	}
}

// downloadUpdate скачивает архив релиза в папку «Загрузки» и возвращает путь к файлу
func downloadUpdate(url string) (string, error) {
	home, err := os.UserHomeDir()
	if err != nil {
		return "", err
	}
	dir := filepath.Join(home, "Downloads")
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return "", err
	}
	client := &http.Client{Timeout: 10 * time.Minute}
	resp, err := client.Get(url)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("GitHub ответил: %s", resp.Status)
	}
	dst := filepath.Join(dir, "EnglishKids-update.zip")
	tmp := dst + ".part"
	f, err := os.Create(tmp)
	if err != nil {
		return "", err
	}
	n, err := io.Copy(f, io.LimitReader(resp.Body, 300<<20))
	f.Close()
	if err != nil || n == 0 {
		os.Remove(tmp)
		return "", fmt.Errorf("загрузка не удалась")
	}
	if err := os.Rename(tmp, dst); err != nil {
		return "", err
	}
	return dst, nil
}
