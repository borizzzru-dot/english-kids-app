package main

import (
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
	"unsafe"
)

func openWindow(url string) error {
	roots := []string{os.Getenv("ProgramFiles(x86)"), os.Getenv("ProgramFiles"), os.Getenv("LocalAppData")}
	// Edge первым: в нём есть естественные «Natural» голоса
	for _, rel := range []string{`Microsoft\Edge\Application\msedge.exe`, `Google\Chrome\Application\chrome.exe`} {
		for _, root := range roots {
			if root == "" {
				continue
			}
			exe := filepath.Join(root, rel)
			if _, err := os.Stat(exe); err == nil {
				return exec.Command(exe, "--app="+url, "--window-size=820,920", "--autoplay-policy=no-user-gesture-required").Start()
			}
		}
	}
	return exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
}

func openURL(u string) error {
	return exec.Command("rundll32", "url.dll,FileProtocolHandler", u).Start()
}

func showInFolder(path string) { exec.Command("explorer", "/select,"+path).Start() }

func openVoiceSettings() error {
	return exec.Command("rundll32", "url.dll,FileProtocolHandler", "ms-settings:speech").Start()
}

// установка офлайн-голосов Windows (с запросом прав администратора)
func installVoices() error {
	script := `Start-Process powershell -Verb RunAs -ArgumentList '-NoExit -Command "Add-WindowsCapability -Online -Name Language.TextToSpeech~~~ru-RU~0.0.1.0; Add-WindowsCapability -Online -Name Language.TextToSpeech~~~en-US~0.0.1.0"'`
	cmd := exec.Command("powershell", "-NoProfile", "-Command", script)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	return cmd.Run()
}

func fatal(msg string) {
	text, _ := syscall.UTF16PtrFromString(msg)
	title, _ := syscall.UTF16PtrFromString("English Kids")
	syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(text)), uintptr(unsafe.Pointer(title)), 0x10)
	os.Exit(1)
}
