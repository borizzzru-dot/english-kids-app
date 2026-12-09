package main

import (
	"crypto/sha256"
	"encoding/hex"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

func TestInstallVoice(t *testing.T) {
	data, err := os.ReadFile("../voices/ru-m1.zip")
	if err != nil {
		t.Skip("нет пакета")
	}
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.Write(data) }))
	defer srv.Close()
	old := voiceBase
	voiceBase = srv.URL + "/"
	defer func() { voiceBase = old }()
	a := &app{dir: t.TempDir(), lib: newLibrary(t.TempDir())}
	sum := sha256.Sum256(data)
	post := func(sha string) int {
		rec := httptest.NewRecorder()
		a.installVoice(rec, httptest.NewRequest("POST", "/api/voices", strings.NewReader(`{"id":"m1","url":"`+srv.URL+`/x.zip","sha":"`+sha+`"}`)))
		return rec.Code
	}
	if post(strings.Repeat("0", 64)) == 200 {
		t.Fatal("плохая сумма принята")
	}
	if c := post(hex.EncodeToString(sum[:])); c != 200 {
		t.Fatal(c)
	}
	if a.lib.find(norm("яблоко"), false, true, "m1") == nil {
		t.Fatal("нет записи")
	}
	if newLibrary(a.dir).voices["m1"].Count == 0 {
		t.Fatal("не загрузился после перезапуска")
	}
}
