#!/usr/bin/env bash
# Focused JVM policy checks, independent of Android/Gradle plugins. Pass cached compiler and JSON source.
set -euo pipefail
task_repo=$(cd -- "$(dirname -- "$0")/.." && pwd)
: "${KOTLIN_COMPILER_CP:?Set compiler runtime classpath}"
: "${KOTLIN_STDLIB:?Set Kotlin stdlib jar}"
: "${JUNIT_JAR:?Set JUnit jar}"
: "${HAMCREST_JAR:?Set Hamcrest jar}"
: "${JSON_SOURCE:?Set JSON-java source directory}"
task_out=$(mktemp -d)
java com.sun.tools.javac.Main -d "$task_out" "$JSON_SOURCE"/org/json/*.java
task_cp="$task_out:$KOTLIN_STDLIB:$JUNIT_JAR:$HAMCREST_JAR"
java -cp "$KOTLIN_COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
    -classpath "$task_cp" -d "$task_out" \
    "$task_repo/app/src/main/java/com/exmore/app/appcore/AppCorePolicyV2.kt" \
    "$task_repo/app/src/main/java/com/exmore/app/cloud/DriveFiles.kt" \
    "$task_repo/app/src/main/java/com/exmore/app/cloud/RecordSync.kt" \
    "$task_repo/app/src/main/java/com/exmore/app/appcore/ResumeProtocol.kt" \
    "$task_repo/app/src/test/java/com/exmore/app/cloud/RecordSyncTest.kt" \
    "$task_repo/app/src/test/java/com/exmore/app/appcore/ResumeProtocolTest.kt" \
    "$task_repo/app/src/test/java/com/exmore/app/appcore/AppCorePolicyV2Test.kt"
java -cp "$task_cp" org.junit.runner.JUnitCore com.exmore.app.appcore.AppCorePolicyV2Test com.exmore.app.appcore.ResumeProtocolTest com.exmore.app.cloud.RecordSyncTest
