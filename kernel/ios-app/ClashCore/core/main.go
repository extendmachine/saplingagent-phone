// The Clash core for the VPN extension. ../include/SaplingClash.h describes the exported functions.
package main

// #include <stdlib.h>
import "C"

import (
	"encoding/json"
	"fmt"
	"unsafe"
)

func main() {}

func answer(work func() (any, error)) (text *C.char) {
	defer func() {
		if problem := recover(); problem != nil {
			text = encode(map[string]any{"error": fmt.Sprint(problem)})
		}
	}()
	result, err := work()
	if err != nil {
		return encode(map[string]any{"error": err.Error()})
	}
	return encode(map[string]any{"result": result})
}

func encode(value any) *C.char {
	data, err := json.Marshal(value)
	if err != nil {
		data = []byte(`{"error":"The answer could not be written."}`)
	}
	return C.CString(string(data))
}

// Reads the profile. Nothing runs yet, so its mistakes are known before the VPN is set up.
//
//export SaplingClashPrepare
func SaplingClashPrepare(request *C.char) *C.char {
	text := C.GoString(request)
	return answer(func() (any, error) {
		var input struct{ Home, Profile string }
		if err := json.Unmarshal([]byte(text), &input); err != nil {
			return nil, err
		}
		return nil, prepare(input.Home, []byte(input.Profile))
	})
}

//export SaplingClashRun
func SaplingClashRun() *C.char {
	return answer(func() (any, error) {
		fd, err := tunnelDescriptor()
		if err != nil {
			return nil, err
		}
		return nil, run(fd)
	})
}

//export SaplingClashCall
func SaplingClashCall(request *C.char) *C.char {
	text := C.GoString(request)
	return answer(func() (any, error) {
		var input struct{ Action, Group, Name string }
		if err := json.Unmarshal([]byte(text), &input); err != nil {
			return nil, err
		}
		switch input.Action {
		case "groups":
			return groups(), nil
		case "select":
			return nil, choose(input.Group, input.Name)
		case "test":
			return nil, test(input.Group)
		default:
			return nil, fmt.Errorf("unknown action %q", input.Action)
		}
	})
}

//export SaplingClashNetworkChanged
func SaplingClashNetworkChanged() { networkChanged() }

//export SaplingClashStop
func SaplingClashStop() { stop() }

//export SaplingClashFree
func SaplingClashFree(text *C.char) { C.free(unsafe.Pointer(text)) }
