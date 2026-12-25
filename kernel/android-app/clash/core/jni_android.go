package main

// #include <stdlib.h>
// int saplingProtect(int descriptor);
import "C"

import (
	"errors"
	"syscall"
	"unsafe"

	"github.com/metacubex/mihomo/component/dialer"
)

// The app itself uses the VPN too (its AI and command line), so Android sends all of this process's
// traffic into it. The core's own connections must be let out, or they would run in a circle.
func init() {
	dialer.DefaultSocketHook = func(_, _ string, connection syscall.RawConn) error {
		done := false
		if err := connection.Control(func(descriptor uintptr) {
			done = C.saplingProtect(C.int(descriptor)) != 0
		}); err != nil {
			return err
		}
		if !done {
			return errors.New("Android did not let the connection out of the VPN")
		}
		return nil
	}
}

//export saplingCall
func saplingCall(request unsafe.Pointer, length C.int, size *C.int) unsafe.Pointer {
	answer := call(C.GoBytes(request, length))
	*size = C.int(len(answer))
	return C.CBytes(answer)
}
