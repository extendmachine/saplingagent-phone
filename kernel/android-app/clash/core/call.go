package main

import (
	"encoding/json"
	"fmt"
)

func main() {}

// call runs one request from ClashCore.java and always answers JSON: {"result":…} or {"error":"…"}.
func call(request []byte) (answer []byte) {
	defer func() {
		if problem := recover(); problem != nil {
			answer = encode(map[string]any{"error": fmt.Sprint(problem)})
		}
	}()
	result, err := handle(request)
	if err != nil {
		return encode(map[string]any{"error": err.Error()})
	}
	return encode(map[string]any{"result": result})
}

func handle(request []byte) (any, error) {
	var input struct {
		Action, Home, Profile, Group, Name string
		Descriptor                         int
		Link                               linkRequest
	}
	if err := json.Unmarshal(request, &input); err != nil {
		return nil, err
	}
	switch input.Action {
	case "prepare": // Nothing runs yet, so a profile's mistakes are known before the VPN is set up.
		return nil, prepare(input.Home, []byte(input.Profile))
	case "run":
		return nil, run(input.Descriptor)
	case "stop":
		stop()
		return nil, nil
	case "network":
		networkChanged()
		return nil, nil
	case "groups":
		return groups(), nil
	case "select":
		return nil, choose(input.Group, input.Name)
	case "test":
		return nil, test(input.Group)
	case "keys":
		return keys()
	case "link":
		return startLink(input.Link)
	case "unlink":
		stopLink()
		return nil, nil
	}
	return nil, fmt.Errorf("unknown action %q", input.Action)
}

func encode(value any) []byte {
	data, err := json.Marshal(value)
	if err != nil {
		return []byte(`{"error":"The answer could not be written."}`)
	}
	return data
}
