package actions

import (
	"context"
	"image"
	"image/color"
	"strings"
	"testing"
	"time"

	"golang.org/x/image/draw"

	"github.com/DIYgod/pinky/internal/driver"
	"github.com/DIYgod/pinky/internal/screen"
)

type fake struct {
	driver.Device
	screens []*screen.Screen // the last one repeats
	taps    []screen.Point
	swipes  [][2]screen.Point
	typed   []driver.TypeOptions
	picture image.Image
}

func (f *fake) Observe(context.Context, driver.ObserveOptions) (*screen.Screen, error) {
	s := f.screens[0]
	if len(f.screens) > 1 {
		f.screens = f.screens[1:]
	}
	return s, nil
}
func (f *fake) Tap(_ context.Context, p screen.Point, _ driver.TapOptions) error {
	f.taps = append(f.taps, p)
	return nil
}
func (f *fake) Swipe(_ context.Context, a, b screen.Point, _ time.Duration) error {
	f.swipes = append(f.swipes, [2]screen.Point{a, b})
	return nil
}
func (f *fake) Type(_ context.Context, _ string, o driver.TypeOptions) error {
	f.typed = append(f.typed, o)
	return nil
}
func (f *fake) Screenshot(context.Context) (image.Image, error) {
	if f.picture != nil {
		return f.picture, nil
	}
	return image.NewRGBA(image.Rect(0, 0, 1206, 2622)), nil
}

func page(elements ...screen.Element) *screen.Screen {
	return &screen.Screen{Width: 1206, Height: 2622, App: screen.App{ID: "com.example"}, Elements: elements}
}

func do(t *testing.T, p *Phone, action, input string) map[string]any {
	t.Helper()
	answer, err := p.Do(context.Background(), action, []byte(input))
	if err != nil {
		t.Fatalf("%s %s: %v", action, input, err)
	}
	return answer
}

func TestScreenUsesPointsAndTapHitsTheElement(t *testing.T) {
	f := &fake{screens: []*screen.Screen{page(
		screen.Element{Role: screen.RoleOther, Bounds: screen.Rect{W: 1206, H: 2622}},
		screen.Element{Role: screen.RoleButton, Label: "直连", States: []string{screen.StateSelected}, Bounds: screen.Rect{X: 765, Y: 612, W: 294, H: 102}},
	)}}
	p := &Phone{Device: f, ShortSide: 402}
	text := do(t, p, "screen", "")["text"].(string)
	if !strings.Contains(text, "Screen: 402x874 points") || !strings.Contains(text, `[0] button "直连" selected [255,204,98,34]`) {
		t.Fatal(text)
	}
	do(t, p, "tap", `{"node":0}`)
	if f.taps[0] != (screen.Point{X: 912, Y: 663}) {
		t.Fatal(f.taps)
	}
	if x, y := (element{rect{44, 137, 314, 48}, screen.RoleSwitch, ""}).target(); x != 322 || y != 161 {
		t.Fatal("a switch row is tapped in the wrong place", x, y)
	}
	if _, err := p.Do(context.Background(), "tap", []byte(`{"node":1}`)); err == nil {
		t.Fatal("a missing element was tapped")
	}
}

func TestLandscapeKeepsTheScale(t *testing.T) {
	p := &Phone{ShortSide: 402}
	if err := p.measure(2622, 1206); err != nil || p.scale != 3 || p.width != 874 || p.height != 402 {
		t.Fatal(err, p.scale, p.width, p.height)
	}
}

func TestTapWaitsForANotificationBanner(t *testing.T) {
	banner := screen.Element{Role: screen.RoleButton, Label: "Chat", ID: screen.NotificationID("com.chat"), Bounds: screen.Rect{X: 24, Y: 174, W: 1158, H: 200}}
	f := &fake{screens: []*screen.Screen{page(), page(banner), page()}}
	p := &Phone{Device: f, ShortSide: 402}
	start := time.Now()
	do(t, p, "tap", `{"x":25,"y":97}`)
	if len(f.taps) != 1 || time.Since(start) < time.Second {
		t.Fatal("the tap did not wait", f.taps)
	}
	if !bannerAt(page(banner), screen.Point{X: 75, Y: 291}) || bannerAt(page(banner), screen.Point{X: 75, Y: 900}) {
		t.Fatal("the banner's area is wrong")
	}
}

func TestOldElementIsNotTappedInAnotherApp(t *testing.T) {
	other := page()
	other.App.ID = "com.other"
	button := screen.Element{Role: screen.RoleButton, Label: "Done", Bounds: screen.Rect{X: 60, Y: 246, W: 174, H: 108}}
	f := &fake{screens: []*screen.Screen{page(button), other}}
	p := &Phone{Device: f, ShortSide: 402}
	do(t, p, "screen", "")
	if _, err := p.Do(context.Background(), "tap", []byte(`{"node":0}`)); err == nil || len(f.taps) != 0 {
		t.Fatal("the home screen was tapped with an old position", err, f.taps)
	}
}

func TestFloatingWindowMovesAwayOnlyWhenItCovers(t *testing.T) {
	picture := image.NewRGBA(image.Rect(0, 0, 1206, 2622))
	draw.Draw(picture, picture.Bounds(), image.White, image.Point{}, draw.Src)
	window := image.Rect(64*3, 686*3, 392*3, 830*3)
	draw.Draw(picture, window, image.NewUniform(color.RGBA{0x1B, 0x1F, 0x19, 255}), image.Point{}, draw.Src)
	for x := window.Min.X + 40; x < window.Max.X-60; x += 30 { // text
		draw.Draw(picture, image.Rect(x, 700*3, x+15, 710*3), image.White, image.Point{}, draw.Src)
	}
	f := &fake{screens: []*screen.Screen{page()}, picture: picture}
	p := &Phone{Device: f, ShortSide: 402}
	do(t, p, "tap", `{"x":200,"y":300,"window":true}`)
	if len(f.swipes) != 0 {
		t.Fatal("the window moved without need", f.swipes)
	}
	do(t, p, "tap", `{"x":200,"y":741,"window":true}`)
	if len(f.swipes) != 1 || f.swipes[0][0].Y < 700*3 || f.swipes[0][1].Y > 200*3 || len(f.taps) != 2 {
		t.Fatal("the window did not move away", f.swipes, f.taps)
	}
	do(t, p, "screenshot", `{"window":true}`)
	do(t, p, "screenshot", `{"window":true,"move_window":true}`)
	if len(f.swipes) != 2 {
		t.Fatal("move_window did not work", f.swipes)
	}
}

func TestTapFollowsAnElementThatMoved(t *testing.T) {
	row := func(label string, y int) screen.Element {
		return screen.Element{Role: screen.RoleButton, Label: label, Bounds: screen.Rect{X: 150, Y: y, W: 300, H: 90}}
	}
	f := &fake{screens: []*screen.Screen{page(row("A", 300), row("B", 400)), page(row("A", 400), row("B", 500))}}
	p := &Phone{Device: f, ShortSide: 402}
	do(t, p, "screen", "")
	do(t, p, "tap", `{"node":1}`)
	if f.taps[0].Y != 545 {
		t.Fatal("tapped the old position", f.taps)
	}
}

func TestScrollAndType(t *testing.T) {
	f := &fake{screens: []*screen.Screen{page()}}
	p := &Phone{Device: f, ShortSide: 402}
	do(t, p, "scroll", `{"direction":"down"}`)
	if s := f.swipes[0]; s[0].Y <= s[1].Y || s[0].X != s[1].X {
		t.Fatal(s)
	}
	do(t, p, "type", `{"text":"a","replace":true,"enter":true}`)
	do(t, p, "type", `{"text":"a"}`)
	if f.typed[0] != (driver.TypeOptions{Submit: true}) || f.typed[1] != (driver.TypeOptions{Append: true}) {
		t.Fatal(f.typed)
	}
	if picture := do(t, p, "screenshot", "")["image"].(string); picture == "" {
		t.Fatal("no picture")
	}
}
