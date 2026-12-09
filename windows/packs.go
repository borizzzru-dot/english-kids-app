// Языковые пакеты: ZIP с аудиозаписями фраз. Архивы не распаковываются на диск.
package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"path"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode"
)

//go:embed voice-en.zip
var builtinZip []byte

//go:embed voice-ru.zip
var russianZip []byte // нейросетевой русский голос (Supertonic)

const (
	maxPack = 200 << 20
	maxClip = 5 << 20
)

var audioTypes = map[string]string{".mp3": "audio/mpeg", ".wav": "audio/wav", ".ogg": "audio/ogg", ".m4a": "audio/mp4"}
var voiceID = regexp.MustCompile(`^[a-z0-9-]{1,40}$`)
var packID = regexp.MustCompile(`^[0-9]+$`)

type packInfo struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Count int    `json:"count"`
}

type pack struct {
	packInfo
	clips map[string]*zip.File
}

type library struct {
	mu      sync.Mutex
	builtin pack
	russian pack
	user    []pack          // новые первыми
	voices  map[string]pack // скачанные русские голоса по id
}

// norm должна совпадать с тем, как составлены ключи в pack.json
func norm(s string) string {
	s = strings.ReplaceAll(strings.ToLower(s), "’", "'")
	s = strings.ReplaceAll(s, "ё", "е")
	return strings.Join(strings.FieldsFunc(s, func(r rune) bool {
		return !unicode.IsLetter(r) && !unicode.IsNumber(r) && r != '\''
	}), " ")
}

func readEntry(f *zip.File) ([]byte, error) {
	rc, err := f.Open()
	if err != nil {
		return nil, err
	}
	defer rc.Close()
	data, err := io.ReadAll(io.LimitReader(rc, maxClip+1))
	if err == nil && len(data) > maxClip {
		err = errors.New("файл слишком большой")
	}
	return data, err
}

// parsePack понимает pack.json {"name":..,"phrases":{фраза:файл}}
// или просто файлы, названные как фраза: cat.mp3, good morning.wav
func parsePack(data []byte) (pack, error) {
	p := pack{clips: map[string]*zip.File{}}
	zr, err := zip.NewReader(bytes.NewReader(data), int64(len(data)))
	if err != nil {
		return p, errors.New("это не ZIP-архив")
	}
	if len(zr.File) > 20000 {
		return p, errors.New("в архиве слишком много файлов")
	}
	files := map[string]*zip.File{}
	var manifest *zip.File
	for _, f := range zr.File {
		files[f.Name] = f
		if path.Base(f.Name) == "pack.json" {
			manifest = f
		}
	}
	usable := func(f *zip.File) bool {
		return f != nil && audioTypes[strings.ToLower(path.Ext(f.Name))] != "" && f.UncompressedSize64 <= maxClip
	}
	if manifest != nil {
		var m struct {
			Name    string
			Phrases map[string]string
		}
		b, err := readEntry(manifest)
		if err != nil || json.Unmarshal(b, &m) != nil {
			return p, errors.New("ошибка в файле pack.json")
		}
		p.Name = m.Name
		for phrase, file := range m.Phrases {
			if f := files[path.Join(path.Dir(manifest.Name), file)]; usable(f) && norm(phrase) != "" {
				p.clips[norm(phrase)] = f
			}
		}
	} else {
		for _, f := range zr.File {
			// архиваторы Windows могут писать русские имена не в UTF-8
			if usable(f) && !f.NonUTF8 {
				base := path.Base(f.Name)
				if k := norm(strings.TrimSuffix(base, path.Ext(base))); k != "" {
					p.clips[k] = f
				}
			}
		}
	}
	p.Count = len(p.clips)
	if p.Count == 0 {
		return p, errors.New("в архиве нет подходящих записей (mp3, wav, ogg, m4a; русские имена должны быть в UTF-8)")
	}
	return p, nil
}

func newLibrary(dir string) *library {
	l := &library{voices: map[string]pack{}}
	l.builtin, _ = parsePack(builtinZip)
	l.russian, _ = parsePack(russianZip)
	metas, _ := filepath.Glob(filepath.Join(dir, "packs", "*.json"))
	sort.Sort(sort.Reverse(sort.StringSlice(metas)))
	for _, m := range metas {
		id := strings.TrimSuffix(filepath.Base(m), ".json")
		var info packInfo
		b, err := os.ReadFile(m)
		if err != nil || json.Unmarshal(b, &info) != nil || !packID.MatchString(id) {
			continue
		}
		data, err := os.ReadFile(filepath.Join(dir, "packs", id+".zip"))
		if err != nil {
			continue
		}
		p, err := parsePack(data)
		if err != nil {
			continue
		}
		p.ID, p.Name = id, info.Name
		l.user = append(l.user, p)
	}
	vs, _ := filepath.Glob(filepath.Join(dir, "voices", "*.zip"))
	for _, v := range vs {
		id := strings.TrimSuffix(filepath.Base(v), ".zip")
		if data, err := os.ReadFile(v); err == nil && voiceID.MatchString(id) {
			if p, err := parsePack(data); err == nil {
				p.ID = id
				l.voices[id] = p
			}
		}
	}
	return l
}

func (l *library) find(key string, builtin, russian bool, voice string) *zip.File {
	l.mu.Lock()
	defer l.mu.Unlock()
	if v, ok := l.voices[voice]; ok && russian {
		if f := v.clips[key]; f != nil {
			return f
		}
	}
	for _, p := range l.user {
		if f := p.clips[key]; f != nil {
			return f
		}
	}
	if f := l.russian.clips[key]; russian && f != nil {
		return f
	}
	if builtin {
		return l.builtin.clips[key]
	}
	return nil
}

func (a *app) clip(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	f := a.lib.find(norm(q.Get("t")), q.Get("builtin") == "1", q.Get("ru") == "1", q.Get("rv"))
	if f == nil {
		w.WriteHeader(http.StatusNoContent)
		return
	}
	data, err := readEntry(f)
	if err != nil {
		http.Error(w, "запись повреждена", http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", audioTypes[strings.ToLower(path.Ext(f.Name))])
	w.Write(data)
}

func (a *app) listPacks(w http.ResponseWriter, r *http.Request) {
	a.lib.mu.Lock()
	defer a.lib.mu.Unlock()
	out := []packInfo{}
	for _, p := range a.lib.user {
		out = append(out, p.packInfo)
	}
	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(out)
}

func (a *app) addPack(w http.ResponseWriter, r *http.Request) {
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxPack))
	if err != nil {
		http.Error(w, "Файл не прочитан или больше 200 МБ", http.StatusBadRequest)
		return
	}
	p, err := parsePack(data)
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}
	p.ID = strconv.FormatInt(time.Now().UnixNano(), 10)
	if p.Name == "" {
		p.Name = r.URL.Query().Get("name")
	}
	if n := []rune(p.Name); len(n) > 80 {
		p.Name = string(n[:80])
	}
	dir := filepath.Join(a.dir, "packs")
	meta, _ := json.Marshal(p.packInfo)
	if os.MkdirAll(dir, 0o700) != nil ||
		writeFile(filepath.Join(dir, p.ID+".zip"), data) != nil ||
		writeFile(filepath.Join(dir, p.ID+".json"), meta) != nil {
		http.Error(w, "Не удалось сохранить пакет", http.StatusInternalServerError)
		return
	}
	a.lib.mu.Lock()
	defer a.lib.mu.Unlock()
	a.lib.user = append([]pack{p}, a.lib.user...)
	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(p.packInfo)
}

func (a *app) deletePack(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if !packID.MatchString(id) {
		http.Error(w, "неверный пакет", http.StatusBadRequest)
		return
	}
	a.lib.mu.Lock()
	defer a.lib.mu.Unlock()
	for i, p := range a.lib.user {
		if p.ID == id {
			os.Remove(filepath.Join(a.dir, "packs", id+".json"))
			os.Remove(filepath.Join(a.dir, "packs", id+".zip"))
			a.lib.user = append(a.lib.user[:i], a.lib.user[i+1:]...)
			return
		}
	}
	http.Error(w, "пакет не найден", http.StatusNotFound)
}

var voiceBase = "https://raw.githubusercontent.com/borizzzru-dot/english-kids-app/"

func (a *app) listVoices(w http.ResponseWriter, r *http.Request) {
	a.lib.mu.Lock()
	defer a.lib.mu.Unlock()
	ids := []string{}
	for id := range a.lib.voices {
		ids = append(ids, id)
	}
	sort.Strings(ids)
	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(ids)
}

// installVoice скачивает голос из репозитория проекта и проверяет контрольную сумму
func (a *app) installVoice(w http.ResponseWriter, r *http.Request) {
	var in struct{ ID, URL, SHA string }
	if json.NewDecoder(r.Body).Decode(&in) != nil || !voiceID.MatchString(in.ID) ||
		!strings.HasPrefix(in.URL, voiceBase) || len(in.SHA) != 64 {
		http.Error(w, "неверный запрос", http.StatusBadRequest)
		return
	}
	resp, err := (&http.Client{Timeout: 5 * time.Minute}).Get(in.URL)
	if err != nil {
		http.Error(w, "нет связи с GitHub", http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, maxPack))
	if err != nil || resp.StatusCode != http.StatusOK {
		http.Error(w, "не удалось скачать голос", http.StatusBadGateway)
		return
	}
	if sum := sha256.Sum256(data); hex.EncodeToString(sum[:]) != strings.ToLower(in.SHA) {
		http.Error(w, "файл голоса повреждён", http.StatusBadGateway)
		return
	}
	p, err := parsePack(data)
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadGateway)
		return
	}
	p.ID = in.ID
	dir := filepath.Join(a.dir, "voices")
	if os.MkdirAll(dir, 0o700) != nil || writeFile(filepath.Join(dir, in.ID+".zip"), data) != nil {
		http.Error(w, "не удалось сохранить голос", http.StatusInternalServerError)
		return
	}
	a.lib.mu.Lock()
	a.lib.voices[in.ID] = p
	a.lib.mu.Unlock()
}

func (a *app) deleteVoice(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if !voiceID.MatchString(id) {
		http.Error(w, "неверный голос", http.StatusBadRequest)
		return
	}
	os.Remove(filepath.Join(a.dir, "voices", id+".zip"))
	a.lib.mu.Lock()
	delete(a.lib.voices, id)
	a.lib.mu.Unlock()
}
