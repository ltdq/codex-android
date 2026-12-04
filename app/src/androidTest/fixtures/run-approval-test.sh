#!/usr/bin/env bash
# From the repository root, run on an Android 17 emulator with OpenSSH and python3 on the host.
set -eu
serial=${1:?Usage: run-approval-test.sh emulator-SERIAL}
adb_for_test() { adb -s "$serial" "$@"; }
fixture_dir=$(mktemp -d)
port=$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')
sshd_bin=$(command -v sshd)
fixture_user=$(id -un)
key_file="cache/notification-fixture-key-$port"
cleanup() {
    if [ -f "$fixture_dir/pid" ]; then kill "$(cat "$fixture_dir/pid")" 2>/dev/null || true; fi
    adb_for_test reverse --remove "tcp:$port" >/dev/null 2>&1 || true
    adb_for_test shell run-as com.cy.codex rm -f "$key_file" >/dev/null 2>&1 || true
    rm -rf "$fixture_dir"
}
trap cleanup EXIT
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb_for_test install -r app/build/outputs/apk/debug/app-debug.apk
adb_for_test install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
ssh-keygen -q -t ed25519 -N '' -f "$fixture_dir/host"
ssh-keygen -q -t ed25519 -N '' -f "$fixture_dir/client"
cp app/src/androidTest/fixtures/approval-proxy.py "$fixture_dir/codex"
cat > "$fixture_dir/sshd_config" <<EOF
Port $port
ListenAddress 127.0.0.1
HostKey $fixture_dir/host
PidFile $fixture_dir/pid
AuthorizedKeysFile $fixture_dir/client.pub
StrictModes no
UsePAM no
PasswordAuthentication no
KbdInteractiveAuthentication no
DisableForwarding yes
AllowUsers $fixture_user
EOF
"$sshd_bin" -f "$fixture_dir/sshd_config" -E "$fixture_dir/sshd.log"
fingerprint=$(ssh-keygen -lf "$fixture_dir/host.pub" | awk '{print $2}')
adb_for_test reverse "tcp:$port" "tcp:$port"
adb_for_test shell -T run-as com.cy.codex tee "$key_file" <"$fixture_dir/client" >/dev/null
adb_for_test shell am instrument -w -e class com.cy.codex.ApprovalRoundTripTest \
    -e approvalFixturePort "$port" -e approvalFixtureUser "$fixture_user" \
    -e approvalFixtureFingerprint "$fingerprint" -e approvalFixtureCommand "$fixture_dir/codex" \
    com.cy.codex.test/androidx.test.runner.AndroidJUnitRunner | tee "$fixture_dir/test-result"
grep -Fq 'OK (1 test)' "$fixture_dir/test-result"
