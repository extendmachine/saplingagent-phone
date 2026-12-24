// Command probe runs phone actions from a Mac over USB, for development:
//
//	probe -udid <udid> -width <points> screen  tap '{"node":3}'  screen
//
// Each action may be followed by its JSON input. Pictures are written to -pictures.
package main

import (
	"context"
	"encoding/base64"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/DIYgod/pinky/internal/driver/ios"
	"github.com/DIYgod/pinky/ios/sapling/actions"
)

func main() {
	udid := flag.String("udid", "", "the phone's UDID")
	width := flag.Float64("width", 402, "width of the upright screen in points")
	pictures := flag.String("pictures", ".", "folder for pictures")
	flag.Parse()
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Minute)
	defer cancel()
	provider := ios.NewProvider()
	provider.Only = map[string]bool{*udid: true}
	defer provider.Close()
	if _, err := provider.List(ctx); err != nil {
		fmt.Fprintln(os.Stderr, "probe:", err)
	}
	device, err := provider.Open(ctx, *udid)
	if err != nil {
		fmt.Fprintln(os.Stderr, "probe:", err)
		os.Exit(1)
	}
	defer device.Close()
	phone := &actions.Phone{Device: device, ShortSide: *width}
	args := flag.Args()
	for i := 0; i < len(args); i++ {
		action, input := args[i], ""
		if i+1 < len(args) && strings.HasPrefix(args[i+1], "{") {
			i++
			input = args[i]
		}
		start := time.Now()
		answer, err := phone.Do(ctx, action, []byte(input))
		fmt.Printf("== %s %s (%v)\n", action, input, time.Since(start).Round(time.Millisecond))
		if err != nil {
			fmt.Println("error:", err)
			continue
		}
		if picture, ok := answer["image"].(string); ok {
			raw, _ := base64.StdEncoding.DecodeString(picture)
			name := filepath.Join(*pictures, fmt.Sprintf("%d.jpg", i))
			_ = os.WriteFile(name, raw, 0o600)
			answer["image"] = name
		}
		if text, ok := answer["text"]; ok {
			fmt.Println(text)
		} else {
			fmt.Println(answer)
		}
	}
}
