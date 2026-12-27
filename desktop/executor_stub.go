//go:build !windows

package main

func ExecuteAction(a Action) (bool, string) {
	return true, "stub: " + a.Tool
}
func shellOpen(target string) error {
	return nil
}
