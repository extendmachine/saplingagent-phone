package actions

import (
	"context"
	"image"
	"math"
	"time"
)

// The app's floating progress window (FloatingWindowView) lies over other apps and takes touches,
// but iOS lists it nowhere. It is found in a picture by its background, #1B1F19, and shape.
var windowColor = [3]int{0x1B, 0x1F, 0x19}

const (
	windowStep   = 4 // points between the looked-at pixels
	windowMargin = 8
)

// clear moves the floating window to the other half of the screen when it covers a position, or
// wherever it is when x is not a number.
func (p *Phone) clear(ctx context.Context, x, y float64) error {
	img, err := p.Device.Screenshot(ctx)
	if err != nil {
		return explain(err)
	}
	w, ok := findWindow(img, p.scale)
	if !ok || !math.IsNaN(x) && (x < w.x-windowMargin || x > w.x+w.w+windowMargin || y < w.y-windowMargin || y > w.y+w.h+windowMargin) {
		return nil
	}
	cx, cy := w.center()
	if err := p.swipe(ctx, cx, cy, cx, p.height-cy, 300*time.Millisecond); err != nil {
		return err
	}
	select {
	case <-time.After(700 * time.Millisecond):
		return nil
	case <-ctx.Done():
		return ctx.Err()
	}
}

// findWindow returns the largest connected area of the window's colour that has its shape.
func findWindow(img image.Image, scale float64) (rect, bool) {
	size := img.Bounds()
	step := int(windowStep * scale)
	if step < 1 {
		return rect{}, false
	}
	cols, rows := size.Dx()/step, size.Dy()/step
	match := make([]bool, cols*rows)
	for r := range rows {
		for c := range cols {
			red, green, blue, _ := img.At(size.Min.X+c*step+step/2, size.Min.Y+r*step+step/2).RGBA()
			match[r*cols+c] = near(red, windowColor[0]) && near(green, windowColor[1]) && near(blue, windowColor[2])
		}
	}
	best, bestCount := rect{}, 0
	for start := range match {
		if !match[start] {
			continue
		}
		match[start] = false
		queue, count := []int{start}, 0
		minC, maxC, minR, maxR := cols, 0, rows, 0
		for len(queue) > 0 {
			at := queue[len(queue)-1]
			queue = queue[:len(queue)-1]
			c, r := at%cols, at/cols
			count++
			minC, maxC, minR, maxR = min(minC, c), max(maxC, c), min(minR, r), max(maxR, r)
			for _, n := range [][2]int{{c - 1, r}, {c + 1, r}, {c, r - 1}, {c, r + 1}} {
				if n[0] >= 0 && n[0] < cols && n[1] >= 0 && n[1] < rows && match[n[1]*cols+n[0]] {
					match[n[1]*cols+n[0]] = false
					queue = append(queue, n[1]*cols+n[0])
				}
			}
		}
		w, h := maxC-minC+1, maxR-minR+1
		shape := float64(w) / float64(h) // the window is 340 by 150
		if count > bestCount && w*windowStep >= 100 && shape > 1.7 && shape < 3 && count*2 > w*h {
			bestCount = count
			best = rect{float64(minC * windowStep), float64(minR * windowStep), float64(w * windowStep), float64(h * windowStep)}
		}
	}
	return best, bestCount > 0
}

func near(value uint32, want int) bool {
	d := int(value>>8) - want
	return d >= -5 && d <= 5
}
