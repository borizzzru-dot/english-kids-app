# English Kids

Программа для изучения английского языка детьми 2–4 классов: слова по темам, 6 игр, прописи (буквы, цифры, слова), русская и английская нейросетевая озвучка без интернета.

* `windows/` — Windows-версия (Go, одна страница `index.html` встроена в exe, локальный сервер 127.0.0.1).
* `android/` — Android-версия (WebView, стиль «жидкое стекло»); `web/build.py` берёт общую страницу из `windows/index.html` и добавляет стили и мост.
* `windows/voice-en.zip`, `windows/voice-ru.zip` — озвучка (англ.: Kokoro, рус.: Supertonic 3). Формат: ZIP с аудио и `pack.json`.

## Сборка
Windows: `cd windows && go test ./... && CGO_ENABLED=0 GOOS=windows GOARCH=amd64 go build -trimpath -ldflags "-H windowsgui -s -w" -o EnglishKids.exe .`

Android: нужны JDK 17+, python3 и папка `tools` (aapt2, android-framework.jar, dex2jar, uber-apk-signer), см. `android/ПРОЧТИ-Android.txt`. Подписной ключ в репозиторий не входит — создайте свой `signing.keystore`.

## Лицензии
Код проекта — по вашему выбору (лицензия не задана). Модели озвучки имеют собственные лицензии: Kokoro (Apache-2.0), Supertonic 3 (OpenRAIL-M) — проверьте условия перед публикацией.
