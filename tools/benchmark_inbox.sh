#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
classes="${BENCHMARK_CLASSES:-app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes}"
dependency() {
    local version
    version=$(awk -F'"' -v key="$1" '$1 == key " = " {print $2; exit}' gradle/libs.versions.toml)
    find "$cache/$2/$version" -name "$3-$version.jar" -print -quit
}
classpath="$classes:$(dependency jsoup org.jsoup/jsoup jsoup):$(dependency kotlin org.jetbrains.kotlin/kotlin-stdlib kotlin-stdlib)"
source_file=tools/InboxBenchmark.java
mapper=com.hiosdra.hreader.adapter.persistence.ArticlePersistenceMappersKt
if javap -classpath "$classpath" "$mapper" | grep -q 'toEntity(com.hiosdra.hreader.core.domain.model.Entry);'; then
    directory=$(mktemp -d)
    trap 'rm -f "$directory/InboxBenchmark.java"; rmdir "$directory"' EXIT
    source_file="$directory/InboxBenchmark.java"
    sed 's/toEntity(entry, null)/toEntity(entry)/;s/toEntity(fetched.get(i), local)/toEntity(fetched.get(i))/' \
        tools/InboxBenchmark.java > "$source_file"
fi
java -Xms512m -Xmx512m -XX:ActiveProcessorCount=2 "$@" -cp "$classpath" "$source_file"
