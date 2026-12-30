#!/usr/bin/env bash
# This script owns a fresh, disposable GitHub-hosted emulator. Never target an attached phone.
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted ]]
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/build-tools/36.0.0:$PATH"
export ANDROID_AVD_HOME="$RUNNER_TEMP/migration-avd"
mkdir -p "$ANDROID_AVD_HOME" migration
pkg=com.whitemoon319.ocvault
file=out/chisu-3.0.0-rc.1.apk
cert=0fe306f66bc438b541986a90259634dccc271dae8eb31506514983f6446c6d75
check_apk() {
  apksigner verify --print-certs "$1" > migration/signature.txt
  grep -F "certificate SHA-256 digest: $cert" migration/signature.txt
  aapt2 dump badging "$1" > migration/package.txt
  grep -F "package: name='$pkg'" migration/package.txt | grep -F "versionName='$2'"
}
sudo setfacl -m u:"$USER":rw /dev/kvm
image='system-images;android-35;google_apis;x86_64'
sdkmanager 'emulator' 'platform-tools' 'build-tools;36.0.0' "$image"
check_apk "$file" 3.0.0-rc.1
dir="$ANDROID_AVD_HOME/upgrade.avd"
echo no | avdmanager create avd -n upgrade -k "$image" --device pixel_4 --path "$dir"
test -s "$dir/config.ini"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-35\n' "$dir" > "$ANDROID_AVD_HOME/upgrade.ini"
emulator -avd upgrade -no-window -port 5562 -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -memory 3072 > migration/boot.log 2>&1 &
serial=emulator-5562
trap 'adb -s "$serial" emu kill >/dev/null 2>&1 || true' EXIT
adb_ci() { adb -s "$serial" "$@"; }
while read -r version digest; do
  apk="$RUNNER_TEMP/$version.apk"
  curl -fsSL --retry 3 "https://github.com/WhiteMoon319/ocvault/releases/download/v$version/chisu-$version.apk" -o "$apk"
  echo "$digest  $apk" | sha256sum -c -
  check_apk "$apk" "$version"
done <<'VERSIONS'
2.3.1 b74656e0538de78500b1fe892692befae84b532d351ad33173f3477dc1059c62
2.4.0 93d847e17b6a9e023c5a4956eb78c8392aa64bc1e240494b6540c562ec6a285d
2.5.0 d5e84f604377ade63492f984c458aff5249c0b4e1080bc5a830d26458e68fb4c
2.6.0 813c0141f234e9d538f32bea7eab1f44b89540ee13f824ae389149282e967b4b
2.7.0 1b597d58eee18845084589764902ae017106103d498859978214b1f3f1bc4958
2.8.0 b4eb37fddde2ee1eccaf00b08dbf2b141ca8355602134911ad569ba361d84076
2.9.0 5ba55bd08494117b381204a5ffe6659fcc7a8d17c614d7b7bf93e9909085627a
3.0.0-alpha.1 1c258bfd648ebf3ced42a2a61927c2a308807650b27dff02d76ffff31ad36498
3.0.0-alpha.2 5720fa22dbd37313603b1bd38ab53c7a6f34b70789f539ba86df3243ffe0b38d
3.0.0-alpha.3 67dd255dd0e88172668182f82cdf81c5c9981c3817cd6c3d5e97bb8103bcdca7
3.0.0-alpha.4 f9be894f82438dcee8a087cf60ccebd7383cec271318d38fffaef6c0664e9a8c
3.0.0-beta.1 3ce6250e1de8237aaf1884a966c054b98b4af15f9d844981c1651765a8e4045f
VERSIONS
timeout 180 adb -s "$serial" wait-for-device
for _ in {1..120}; do [[ $(adb_ci shell getprop sys.boot_completed | tr -d '\r') == 1 ]] && break; sleep 2; done
[[ $(adb_ci shell getprop sys.boot_completed | tr -d '\r') == 1 ]]
adb_ci shell input keyevent 82
launch() {
  adb_ci shell am start -W -n "$pkg/$pkg.MainActivity" | tee -a migration/starts.log
  sleep 6
  adb_ci shell pidof "$pkg"
  adb_ci shell dumpsys activity activities > migration/activity.txt
  grep -E '(mResumedActivity|topResumedActivity|ResumedActivity).*com.whitemoon319.ocvault/' migration/activity.txt | sed -n "1,2p"
}
upgrade() {
  local original= now= version
  for version in "$@"; do
    echo "Installing $version"
    adb_ci install -r "$RUNNER_TEMP/$version.apk"
    launch
    now=$(adb_ci shell pm list packages -U "$pkg")
    if [[ -z $original ]]; then original=$now; fi
    [[ "$now" == "$original" ]]
  done
  adb_ci install -r "$file"
  launch
  [[ $(adb_ci shell pm list packages -U "$pkg") == "$original" ]]
  echo "PASS $* -> 3.0.0-rc.1" | tee -a migration/routes.log
  adb_ci uninstall "$pkg"
}
upgrade 2.3.1
upgrade 2.9.0
upgrade 3.0.0-alpha.1
upgrade 3.0.0-alpha.2
upgrade 3.0.0-alpha.3
upgrade 3.0.0-alpha.4
upgrade 3.0.0-beta.1
upgrade 2.3.1 2.4.0 2.5.0 2.6.0 2.7.0 2.8.0 2.9.0 3.0.0-alpha.1 3.0.0-alpha.2 3.0.0-alpha.3 3.0.0-alpha.4 3.0.0-beta.1
