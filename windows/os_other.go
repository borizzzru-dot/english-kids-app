//go:build !windows

package main

import (
	"errors"
	"log"
)

var errWindows = errors.New("только для Windows")

func openWindow(url string) error { log.Println(url); return nil }
func openURL(u string) error      { log.Println(u); return nil }
func showInFolder(path string)    { log.Println(path) }
func openVoiceSettings() error    { return errWindows }
func installVoices() error        { return errWindows }
func fatal(msg string)            { log.Fatal(msg) }
