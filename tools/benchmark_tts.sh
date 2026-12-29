#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

serial=${1:?Usage: tools/benchmark_tts.sh DEVICE_SERIAL [TRIALS]}
trials=${2:-1}
[[ "$trials" =~ ^[1-9][0-9]*$ ]] || exit 2
benchmark=com.hiosdra.hreader.ttsbenchmark
test_class=com.hiosdra.hreader.adapter.tts.TtsEngineBenchmarkTest
models="supertonic kokoro-v1_0 vits-coqui-pl-mai_female"
target_apk=app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt2 | sort -V | tail -1)

device_adb() {
    adb -s "$serial" "$@"
}

device_adb shell getprop ro.product.cpu.abilist64 | grep -qw arm64-v8a
[[ $(device_adb shell am get-current-user) == 0 ]]
device_adb shell "run-as com.hiosdra.hreader sh -c 'cd files/tts_models && ls -d $models'"
./gradlew --max-workers=1 :app:assembleDebug :app:assembleDebugAndroidTest \
    "-Pandroid.testInstrumentationRunnerArguments.class=$test_class"
[[ $("$aapt" dump packagename "$target_apk") == "$benchmark" ]]
[[ $("$aapt" dump packagename "$test_apk") == "$benchmark.test" ]]
existing=$(device_adb shell pm list packages -u "$benchmark")
if [[ -n "$existing" ]]; then
    echo "A benchmark package already exists on $serial. Leaving it untouched." >&2
    exit 1
fi

installed_target=false
installed_test=false
remove_benchmark() {
    local failed=0
    if $installed_test; then device_adb uninstall --user 0 "$benchmark.test" || failed=1; fi
    if $installed_target; then device_adb uninstall --user 0 "$benchmark" || failed=1; fi
    return "$failed"
}
trap remove_benchmark EXIT

device_adb install -R -t --user 0 "$target_apk"
installed_target=true
device_adb install -R -t --user 0 "$test_apk"
installed_test=true
runner="$benchmark.test/androidx.test.runner.AndroidJUnitRunner"
device_adb shell pm list instrumentation | grep -Fx "instrumentation:$runner (target=$benchmark)"

device_adb shell run-as "$benchmark" mkdir -p files/tts_models
device_adb shell "set -o pipefail; run-as com.hiosdra.hreader tar -cf - -C files/tts_models $models | run-as $benchmark tar -xomf - -C files/tts_models"

measure_case() {
    local trial=$1 model threads steps log thermal
    IFS=: read -r model threads steps <<< "$2"
    local options=(-e model "$model" -e threads "$threads")
    if [[ -n "$steps" ]]; then options+=(-e steps "$steps"); fi
    thermal=$(device_adb shell dumpsys thermalservice | sed -n 's/^Thermal Status: //p')
    if [[ ! "$thermal" =~ ^[0-2]$ ]]; then
        echo "Stopping the benchmark at thermal status ${thermal:-unknown}." >&2
        return 1
    fi
    log="$results/$trial-$model-$threads-${steps:-0}.txt"
    device_adb shell am instrument -w -r -e class "$test_class" -e trial "$trial" "${options[@]}" "$runner" > "$log"
    if ! grep -q '^INSTRUMENTATION_CODE: -1' "$log" || ! grep -q 'OK (1 test)' "$log"; then
        cat "$log" >&2
        return 1
    fi
    grep '^INSTRUMENTATION_STATUS: tts_benchmark=.*wpm=' "$log"
}

run_series() {
    local cases=("$@")
    local trial i index
    for ((trial=1; trial<=trials; trial++)); do
        for ((i=0; i<${#cases[@]}; i++)); do
            index=$((trial % 2 ? i : ${#cases[@]} - 1 - i))
            measure_case "$trial" "${cases[index]}"
        done
    done
}

cases=(
    COQUI_PL_MAI_FEMALE:4 KOKORO:4 SUPERTONIC:4:8 SUPERTONIC:4:4
    KOKORO:1 COQUI_PL_MAI_FEMALE:1 SUPERTONIC:1:8
    KOKORO:2 SUPERTONIC:4:2 COQUI_PL_MAI_FEMALE:2 SUPERTONIC:2:8
    KOKORO:3 COQUI_PL_MAI_FEMALE:3 SUPERTONIC:3:8 SUPERTONIC:4:6
    COQUI_PL_MAI_FEMALE:6 KOKORO:6 SUPERTONIC:6:8
)
mkdir -p build/reports
results=$(mktemp -d build/reports/tts.XXXXXXXX)
echo "Results in $results"
run_series "${cases[@]}"
run_series SUPERTONIC:2:4 SUPERTONIC:4:1 SUPERTONIC:2:1 SUPERTONIC:2:2 SUPERTONIC:2:6
