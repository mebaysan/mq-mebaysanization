package main

import (
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
)

var (
	jarName    = "missing.jar"
	appVersion = "development"
)

func main() {
	executable, err := os.Executable()
	if err != nil {
		exitWithError("resolve the launcher path: %v", err)
	}

	exeDir := filepath.Dir(executable)
	javaExe := filepath.Join(exeDir, "jre", "bin", "java.exe")
	jarPath := filepath.Join(exeDir, "app", jarName)

	for label, path := range map[string]string{
		"bundled Java":    javaExe,
		"application JAR": jarPath,
	} {
		if _, err := os.Stat(path); err != nil {
			exitWithError("%s is missing at %s", label, path)
		}
	}

	dataDir := os.Getenv("MQMANAGER_DATA_DIR")
	if dataDir == "" {
		localAppData := os.Getenv("LOCALAPPDATA")
		if localAppData == "" {
			localAppData, err = os.UserCacheDir()
			if err != nil || localAppData == "" {
				localAppData = filepath.Join(exeDir, "data")
			}
		}
		dataDir = filepath.Join(localAppData, "MQmebaysanization", "data")
	}
	if err := os.MkdirAll(dataDir, 0o700); err != nil {
		exitWithError("create the data directory %s: %v", dataDir, err)
	}

	args := []string{
		"-Xmx512m",
		"-XX:TieredStopAtLevel=1",
		"-XX:+UseSerialGC",
		"-Dspring.jmx.enabled=false",
		"-Dmqmanager.open-browser=true",
		"-jar", jarPath,
	}
	args = append(args, os.Args[1:]...)

	command := exec.Command(javaExe, args...)
	command.Dir = exeDir
	command.Stdin = os.Stdin
	command.Stdout = os.Stdout
	command.Stderr = os.Stderr
	command.Env = withEnv(os.Environ(), "MQMANAGER_DATA_DIR", dataDir)

	if err := command.Run(); err != nil {
		if exitError, ok := err.(*exec.ExitError); ok {
			os.Exit(exitError.ExitCode())
		}
		exitWithError("start MQ mebaysanization %s: %v", appVersion, err)
	}
}

func withEnv(environment []string, key string, value string) []string {
	prefix := strings.ToUpper(key) + "="
	result := make([]string, 0, len(environment)+1)
	for _, entry := range environment {
		upper := strings.ToUpper(entry)
		if strings.HasPrefix(upper, prefix) {
			continue
		}
		result = append(result, entry)
	}
	return append(result, key+"="+value)
}

func exitWithError(format string, args ...any) {
	fmt.Fprintf(os.Stderr, "MQ mebaysanization launcher: "+format+"\n", args...)
	os.Exit(1)
}
