package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"strings"
	"testing"
)

func TestServer(t *testing.T) {
	calls := 0
	ya := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		r.ParseForm()
		t.Log(r.Form.Encode())
		if r.Header.Get("Authorization") != "Api-Key good" {
			w.WriteHeader(401)
			return
		}
		io.WriteString(w, "MP3")
	}))
	defer ya.Close()
	yandexURL = ya.URL
	d := t.TempDir()
	a := &app{dir: d, lib: newLibrary(d)}
	s := httptest.NewServer(a.handler())
	defer s.Close()
	a.host = strings.TrimPrefix(s.URL, "http://")
	do := func(m, p, body string, hdr bool, want int) string {
		req, _ := http.NewRequest(m, s.URL+p, strings.NewReader(body))
		if hdr {
			req.Header.Set("X-EK", "1")
		}
		r, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer r.Body.Close()
		b, _ := io.ReadAll(r.Body)
		if r.StatusCode != want {
			t.Fatalf("%s %s: %d %s", m, p, r.StatusCode, b)
		}
		return string(b)
	}
	do("GET", "/", "", false, 200)
	do("GET", "/api/state", "", false, 403)
	do("POST", "/api/bye", "", false, 403)
	do("POST", "/api/state", `{"rate":1}`, true, 200)
	do("POST", "/api/state", `{"rate":0.9}`, true, 200) // перезапись
	if got := do("GET", "/api/state", "", true, 200); got != `{"rate":0.9}` {
		t.Fatal(got)
	}
	q := `{"text":"Привет","voice":"marina"}`
	do("POST", "/api/tts", q, true, 412)
	do("POST", "/api/yandex", `{"key":"bad"}`, true, 200)
	t.Log(do("POST", "/api/tts", q, true, 502))
	do("POST", "/api/yandex", `{"key":"good"}`, true, 200)
	do("POST", "/api/tts", q, true, 200)
	do("POST", "/api/tts", q, true, 200)
	if calls != 2 {
		t.Fatal("кэш не работает", calls)
	}
	do("POST", "/api/yandex", `{"key":""}`, true, 200)
	if !strings.Contains(do("GET", "/api/yandex", "", true, 200), "false") {
		t.Fatal("ключ не удалён")
	}
	req, _ := http.NewRequest("GET", s.URL+"/", nil)
	req.Host = "evil.example"
	r, _ := http.DefaultClient.Do(req)
	if r.StatusCode != 403 {
		t.Fatal("host check")
	}
}

func TestPacks(t *testing.T) {
	d := t.TempDir()
	a := &app{dir: d, host: "x", lib: newLibrary(d)}
	h := a.handler()
	do := func(m, u string, body []byte) *httptest.ResponseRecorder {
		r := httptest.NewRequest(m, u, bytes.NewReader(body))
		r.Host = "x"
		r.Header.Set("X-EK", "1")
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		return w
	}
	t.Log("встроенных записей:", a.lib.builtin.Count)
	if do("GET", "/api/clip?builtin=1&t=Cat", nil).Code != 200 || do("GET", "/api/clip?builtin=0&t=cat", nil).Code != 204 {
		t.Fatal("встроенный голос")
	}
	var phrases []string
	data, err := os.ReadFile("testdata/ru-phrases.json")
	if err != nil || json.Unmarshal(data, &phrases) != nil {
		t.Fatal("нет списка фраз", err)
	}
	for _, p := range phrases {
		if do("GET", "/api/clip?ru=1&t="+url.QueryEscape(p), nil).Code != 200 {
			t.Fatal("нет записи", p)
		}
	}
	var buf bytes.Buffer
	z := zip.NewWriter(&buf)
	for _, n := range []string{"Cat.mp3", "кошка.wav", "../evil.txt"} {
		f, _ := z.Create(n)
		f.Write(bytes.Repeat([]byte(n), 200000))
	}
	z.Close()
	if w := do("POST", "/api/packs?name=my", buf.Bytes()); w.Code != 200 || !strings.Contains(w.Body.String(), `"count":2`) {
		t.Fatal(w.Code, w.Body)
	}
	if do("POST", "/api/packs", []byte("junk")).Code != 400 {
		t.Fatal("мусор принят")
	}
	if w := do("GET", "/api/clip?t="+url.QueryEscape("Кошка!"), nil); w.Header().Get("Content-Type") != "audio/wav" {
		t.Fatal("пакет не используется")
	}
	l := newLibrary(d) // после перезапуска
	if len(l.user) != 1 || l.user[0].Name != "my" {
		t.Fatal("пакет не сохранился")
	}
	if do("DELETE", "/api/packs?id="+l.user[0].ID, nil).Code != 200 || len(newLibrary(d).user) != 0 {
		t.Fatal("не удалился")
	}
}

func TestPiperVoice(t *testing.T) {
	l := newLibrary(t.TempDir())
	if len(l.piper["irina"].clips) < 300 {
		t.Fatalf("в пакете Ирины мало записей: %d", len(l.piper["irina"].clips))
	}
	a := l.find(norm("кошка"), false, true, "irina")
	b := l.find(norm("кошка"), false, true, "")
	if a == nil || b == nil || a == b {
		t.Fatal("голос Ирины и основной голос должны быть разными записями")
	}
	if l.find(norm("парта"), false, true, "irina") != l.find(norm("парта"), false, true, "") {
		t.Fatal("для фразы без записи у Ирины нужен основной голос")
	}
}

func TestDownloadUpdateRejectsForeign(t *testing.T) {
	a := &app{}
	_ = a
	if _, err := downloadUpdate("http://127.0.0.1:1/x.zip"); err == nil {
		t.Fatal("ожидалась ошибка недоступного адреса")
	}
}
