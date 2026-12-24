// Package actions carries out Saplingagent's phone actions on an iPhone. The app uses it on the
// phone itself (../core) and ../probe uses it from a Mac. Names, inputs and answers match the
// XCUITest runner in PhoneControl, so the AI's tools do not need to know which one answers.
package actions

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	"image/jpeg"
	"math"
	"strings"
	"sync"
	"time"

	"golang.org/x/image/draw"

	"github.com/DIYgod/pinky/internal/driver"
	"github.com/DIYgod/pinky/internal/screen"
)

const maxElements = 400

// Phone is one connected iPhone. Positions in inputs and answers are screen points.
type Phone struct {
	Device driver.Device
	// ShortSide is the width of the upright screen in points.
	ShortSide float64

	mu     sync.Mutex
	scale  float64 // driver pixels per point
	width  float64
	height float64
	frames []element // of the elements in the latest screen answer
	app    string    // in front in that answer
}

type rect struct{ x, y, w, h float64 }

type element struct {
	rect
	role, label string
}

// target is where a finger operates the element. A switch often covers its whole row, while only
// the switch at the row's end reacts.
func (e element) target() (float64, float64) {
	x, y := e.center()
	if e.role == screen.RoleSwitch && e.w > 120 {
		x = e.x + e.w - 36
	}
	return x, y
}

func (r rect) center() (float64, float64) { return r.x + r.w/2, r.y + r.h/2 }

type input struct {
	Node      *int     `json:"node"`
	X         *float64 `json:"x"`
	Y         *float64 `json:"y"`
	X1        *float64 `json:"x1"`
	Y1        *float64 `json:"y1"`
	X2        *float64 `json:"x2"`
	Y2        *float64 `json:"y2"`
	Long      bool     `json:"long"`
	Image     bool     `json:"image"`
	Direction string   `json:"direction"`
	Text      *string  `json:"text"`
	Replace   bool     `json:"replace"`
	Enter     bool     `json:"enter"`
	Key       string   `json:"key"`
	App       string   `json:"app"`
	URL       string   `json:"url"`
	// Window says that the app's floating window is open.
	Window     bool `json:"window"`
	MoveWindow bool `json:"move_window"` // before the picture
}

// Do runs one action at a time.
func (p *Phone) Do(ctx context.Context, action string, raw []byte) (map[string]any, error) {
	p.mu.Lock()
	defer p.mu.Unlock()
	var in input
	if len(raw) > 0 {
		if err := json.Unmarshal(raw, &in); err != nil {
			return nil, fmt.Errorf("the input is not valid: %w", err)
		}
	}
	if in.Window && in.MoveWindow && (action == "screen" || action == "screenshot") {
		if _, err := p.observe(ctx); err != nil {
			return nil, err
		}
		if err := p.clear(ctx, math.NaN(), 0); err != nil {
			return nil, err
		}
	}
	switch action {
	case "status":
		s, err := p.observe(ctx)
		if err != nil {
			return nil, err
		}
		return map[string]any{"ready": true, "app": s.App.ID}, nil
	case "screen":
		return p.screen(ctx, in.Image)
	case "screenshot":
		picture, err := p.picture(ctx)
		if err != nil {
			return nil, err
		}
		return map[string]any{"ok": true, "image": picture}, nil
	case "apps":
		return p.apps(ctx)
	}
	if p.scale == 0 {
		if _, err := p.observe(ctx); err != nil {
			return nil, err
		}
	}
	answer := map[string]any{"ok": true}
	var err error
	switch action {
	case "tap":
		err = p.tap(ctx, in)
	case "swipe":
		if in.X1 == nil || in.Y1 == nil || in.X2 == nil || in.Y2 == nil {
			return nil, errors.New("give x1, y1, x2 and y2")
		}
		if in.Window {
			if err := p.clear(ctx, *in.X1, *in.Y1); err != nil {
				return nil, err
			}
		}
		err = p.swipe(ctx, *in.X1, *in.Y1, *in.X2, *in.Y2, 350*time.Millisecond)
	case "scroll":
		err = p.scroll(ctx, in)
	case "type":
		err = p.enter(ctx, in)
	case "key":
		err = p.key(ctx, in.Key)
	case "open":
		err = p.open(ctx, in)
	default:
		return nil, fmt.Errorf("unknown phone action: %s", action)
	}
	if err != nil {
		return nil, explain(err)
	}
	// Let keyboards and transitions finish, so the next reading shows final positions.
	if s, ok := p.Device.(driver.Settler); ok {
		_, _ = s.WaitSettled(ctx, 1500*time.Millisecond)
	}
	return answer, nil
}

func explain(err error) error {
	if errors.Is(err, driver.ErrLocked) {
		return errors.New("the phone is locked; ask the user to unlock it")
	}
	return err
}

// Reading

func (p *Phone) observe(ctx context.Context) (*screen.Screen, error) {
	s, err := p.Device.Observe(ctx, driver.ObserveOptions{MayCapture: func(*screen.Screen) bool { return false }})
	if err != nil {
		return nil, explain(err)
	}
	if err := p.measure(s.Width, s.Height); err != nil {
		return nil, err
	}
	return s, nil
}

func (p *Phone) measure(w, h int) error {
	if w <= 0 || h <= 0 || p.ShortSide <= 0 {
		return errors.New("the phone reported no screen size")
	}
	p.scale = float64(min(w, h)) / p.ShortSide
	p.width, p.height = float64(w)/p.scale, float64(h)/p.scale
	return nil
}

func (p *Phone) screen(ctx context.Context, picture bool) (map[string]any, error) {
	s, err := p.observe(ctx)
	if err != nil {
		return nil, err
	}
	text, labelled := p.describe(s)
	answer := map[string]any{"text": text, "labelled": labelled}
	if picture {
		if answer["image"], err = p.picture(ctx); err != nil {
			return nil, err
		}
	}
	return answer, nil
}

// describe lists the visible elements, and how many of them have a label.
func (p *Phone) describe(s *screen.Screen) (string, int) {
	p.frames, p.app = p.frames[:0], s.App.ID
	var b strings.Builder
	keyboard := "closed"
	if s.Keyboard {
		keyboard = "open"
	}
	fmt.Fprintf(&b, "App: %s\nScreen: %.0fx%.0f points\nKeyboard: %s\n", s.App.ID, p.width, p.height, keyboard)
	if s.Locked {
		b.WriteString("The phone is locked.\n")
	}
	for _, e := range s.Events {
		b.WriteString(e.Line() + "\n")
	}
	labelled := 0
	for _, e := range s.Elements {
		if len(p.frames) == maxElements {
			b.WriteString("More elements were left out.\n")
			break
		}
		label := strings.TrimSpace(e.Label)
		if label == "" && (e.Role == screen.RoleOther || e.Role == screen.RoleImage || e.Role == screen.RoleText) {
			continue
		}
		f, ok := intersect(p.points(e.Bounds), rect{0, 0, p.width, p.height})
		// Single keys only add noise; type enters text.
		if !ok || (s.Keyboard && e.Role == screen.RoleButton && len([]rune(label)) == 1 && inside(f, s.KeyboardFrame, p.scale)) {
			continue
		}
		fmt.Fprintf(&b, "[%d] %s", len(p.frames), e.Role)
		if label != "" {
			fmt.Fprintf(&b, " %q", cut(label, 300))
			labelled++
		}
		for _, state := range e.States {
			b.WriteString(" " + state)
		}
		fmt.Fprintf(&b, " [%.0f,%.0f,%.0f,%.0f]\n", f.x, f.y, f.w, f.h)
		p.frames = append(p.frames, element{f, e.Role, e.Label})
	}
	if s.Partial {
		b.WriteString("The phone answered slowly, so elements may be missing. Read again if something is not listed.\n")
	}
	if len(p.frames) == 0 {
		b.WriteString("No readable elements. Use phone_screenshot.\n")
	}
	return strings.TrimRight(b.String(), "\n"), labelled
}

func (p *Phone) points(b screen.Rect) rect {
	return rect{float64(b.X) / p.scale, float64(b.Y) / p.scale, float64(b.W) / p.scale, float64(b.H) / p.scale}
}

func intersect(a, b rect) (rect, bool) {
	x1, y1 := math.Max(a.x, b.x), math.Max(a.y, b.y)
	x2, y2 := math.Min(a.x+a.w, b.x+b.w), math.Min(a.y+a.h, b.y+b.h)
	return rect{x1, y1, x2 - x1, y2 - y1}, x2-x1 > 1 && y2-y1 > 1
}

func inside(f rect, area screen.Rect, scale float64) bool {
	x, y := f.center()
	return area.Contains(screen.Point{X: int(x * scale), Y: int(y * scale)})
}

func cut(s string, limit int) string {
	if r := []rune(s); len(r) > limit {
		return string(r[:limit]) + "…"
	}
	return s
}

// picture is a JPEG with one pixel per point, so positions in it can be tapped as they are.
func (p *Phone) picture(ctx context.Context) (string, error) {
	img, err := p.Device.Screenshot(ctx)
	if err != nil {
		return "", explain(err)
	}
	size := img.Bounds()
	if err := p.measure(size.Dx(), size.Dy()); err != nil {
		return "", err
	}
	small := image.NewRGBA(image.Rect(0, 0, int(math.Round(p.width)), int(math.Round(p.height))))
	draw.ApproxBiLinear.Scale(small, small.Bounds(), img, size, draw.Src, nil)
	var b bytes.Buffer
	if err := jpeg.Encode(&b, small, &jpeg.Options{Quality: 75}); err != nil {
		return "", err
	}
	return base64.StdEncoding.EncodeToString(b.Bytes()), nil
}

func (p *Phone) apps(ctx context.Context) (map[string]any, error) {
	list, err := p.Device.Apps(ctx)
	if err != nil {
		return nil, explain(err)
	}
	apps := make([]map[string]string, 0, len(list))
	for _, a := range list {
		apps = append(apps, map[string]string{"name": a.Name, "app": a.ID})
	}
	return map[string]any{"apps": apps}, nil
}

// Acting

func (p *Phone) point(x, y float64) screen.Point {
	x, y = math.Max(0, math.Min(x, p.width-1)), math.Max(0, math.Min(y, p.height-1))
	return screen.Point{X: int(math.Round(x * p.scale)), Y: int(math.Round(y * p.scale))}
}

func (p *Phone) frame(node int) (element, error) {
	if node < 0 || node >= len(p.frames) {
		return element{}, fmt.Errorf("there is no element %d; call phone_screen again", node)
	}
	return p.frames[node], nil
}

func (p *Phone) tap(ctx context.Context, in input) error {
	var x, y float64
	switch {
	case in.Node != nil:
		f, err := p.frame(*in.Node)
		if err != nil {
			return err
		}
		x, y = f.target()
	case in.X != nil && in.Y != nil:
		x, y = *in.X, *in.Y
	default:
		return errors.New("give node, or x and y")
	}
	if in.Window {
		if err := p.clear(ctx, x, y); err != nil {
			return err
		}
	}
	at, err := p.ready(ctx, x, y, in.Node)
	if err != nil {
		return err
	}
	return p.Device.Tap(ctx, at, driver.TapOptions{LongPress: in.Long})
}

// ready looks at the screen once more right before a tap and returns where to tap.
//   - The app an element was read from must still be in front.
//   - Lists move while they load or change, so an element is tapped where it is now.
//   - A tap on a notification banner would open the app that sent it, such as a chat, so it waits
//     until the banner is gone.
func (p *Phone) ready(ctx context.Context, x, y float64, node *int) (screen.Point, error) {
	for try := 0; ; try++ {
		s, err := p.observe(ctx)
		if err != nil {
			return screen.Point{}, err
		}
		if node != nil {
			if s.App.ID != p.app {
				return screen.Point{}, fmt.Errorf("nothing was tapped: %s is in front now instead of %s; read the screen again", s.App.ID, p.app)
			}
			x, y = p.now(s, p.frames[*node]).target()
		}
		at := p.point(x, y)
		if !bannerAt(s, at) {
			return at, nil
		}
		if try == 8 {
			return at, errors.New("a notification covers this position; swipe it up or wait, then read the screen again")
		}
		select {
		case <-time.After(time.Second):
		case <-ctx.Done():
			return at, ctx.Err()
		}
	}
}

// now finds an element read earlier: the nearest one with the same role and label, or else its old
// place, since labels such as counters change by themselves.
func (p *Phone) now(s *screen.Screen, old element) element {
	found, best := old, math.Inf(1)
	if strings.TrimSpace(old.label) == "" {
		return old
	}
	ox, oy := old.center()
	for _, e := range s.Elements {
		if e.Role != old.role || e.Label != old.label {
			continue
		}
		f, ok := intersect(p.points(e.Bounds), rect{0, 0, p.width, p.height})
		if !ok {
			continue
		}
		cx, cy := f.center()
		if d := math.Hypot(cx-ox, cy-oy); d < best {
			found, best = element{f, e.Role, e.Label}, d
		}
	}
	return found
}

func bannerAt(s *screen.Screen, at screen.Point) bool {
	for _, e := range s.Elements {
		if _, ok := screen.NotificationApp(e.ID); ok && e.Bounds.Contains(at) {
			return true
		}
	}
	return false
}

func (p *Phone) swipe(ctx context.Context, x1, y1, x2, y2 float64, d time.Duration) error {
	return p.Device.Swipe(ctx, p.point(x1, y1), p.point(x2, y2), d)
}

func (p *Phone) scroll(ctx context.Context, in input) error {
	area := rect{0, p.height * 0.15, p.width, p.height * 0.7}
	if in.Node != nil {
		f, err := p.frame(*in.Node)
		if err != nil {
			return err
		}
		area = f.rect
	}
	x, y := area.center()
	dx, dy := 0.0, 0.0
	switch in.Direction {
	case "up":
		dy = area.h * 0.35
	case "left":
		dx = area.w * 0.35
	case "right":
		dx = -area.w * 0.35
	default:
		dy = -area.h * 0.35
	}
	if in.Window {
		if err := p.clear(ctx, x-dx, y-dy); err != nil {
			return err
		}
	}
	return p.swipe(ctx, x-dx, y-dy, x+dx, y+dy, 450*time.Millisecond)
}

func (p *Phone) enter(ctx context.Context, in input) error {
	if in.Text == nil {
		return errors.New("give text")
	}
	if in.Node != nil {
		if err := p.tap(ctx, input{Node: in.Node, Window: in.Window}); err != nil {
			return err
		}
		select {
		case <-time.After(700 * time.Millisecond):
		case <-ctx.Done():
			return ctx.Err()
		}
	}
	return p.Device.Type(ctx, *in.Text, driver.TypeOptions{Append: !in.Replace, Submit: in.Enter})
}

func (p *Phone) key(ctx context.Context, key string) error {
	w, h := p.width, p.height
	switch key {
	case "home":
		return p.Device.Key(ctx, driver.KeyHome)
	case "back":
		return p.Device.Key(ctx, driver.KeyBack)
	case "recents":
		return p.swipe(ctx, w/2, h-1, w/2, h*0.55, 900*time.Millisecond)
	case "notifications":
		return p.swipe(ctx, w*0.3, 1, w*0.3, h*0.8, 350*time.Millisecond)
	case "control_center":
		return p.swipe(ctx, w-10, 1, w-10, h*0.6, 350*time.Millisecond)
	}
	return fmt.Errorf("this key is not available: %s", key)
}

func (p *Phone) open(ctx context.Context, in input) error {
	if in.URL == "" {
		if in.App == "" {
			return errors.New("give app or url")
		}
		return p.Device.Launch(ctx, in.App)
	}
	links, ok := p.Device.(driver.LinkOpener)
	if !ok {
		return errors.New("this phone cannot open links")
	}
	app, err := links.LinkApp(ctx, in.URL)
	if err != nil {
		return err
	}
	return links.OpenLink(ctx, in.URL, app)
}
