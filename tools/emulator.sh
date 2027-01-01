#!/bin/bash
# Ставит APK на эмулятор, открывает примерочную и снимает экран: tools/emulator.sh app.apk папка_снимков [программная видеокарта]
set -e
apk=$1; out=$2; gpu=${3:-host}; mkdir -p "$out"
sdk=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
tools=$(ls -d "$sdk"/cmdline-tools/*/bin | tail -1)
export ANDROID_AVD_HOME=$PWD/avd; mkdir -p "$ANDROID_AVD_HOME"
image="system-images;android-34;aosp_atd;x86_64"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
"$tools/sdkmanager" --install emulator platform-tools "$image" > /dev/null
echo no | "$tools/avdmanager" create avd -n phone -k "$image" --force
printf 'hw.lcd.width=450\nhw.lcd.height=1000\nhw.lcd.density=175\nhw.ramSize=4096\nhw.cpu.ncore=4\ndisk.dataPartition.size=4G\n' >> "$ANDROID_AVD_HOME/phone.avd/config.ini"
if [ "$gpu" = host ]; then # видеокарты у сервера нет, ее заменяет Mesa; встроенная в эмулятор на этой сцене падает
  sudo apt-get -qq install -y xvfb libgl1-mesa-dri libegl1 libglx-mesa0 > /dev/null 2>&1
  Xvfb :9 -screen 0 1280x1024x24 +extension GLX > /dev/null 2>&1 &
  export DISPLAY=:9 LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe
fi
"$sdk/emulator/emulator" -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu $gpu > "$out/emulator.log" 2>&1 &
adb=$sdk/platform-tools/adb
timeout 300 "$adb" wait-for-device
timeout 300 bash -c "until [ \"\$($adb shell getprop sys.boot_completed | tr -d '\r')\" = 1 ]; do sleep 3; done"
"$adb" install -r "$apk"
"$adb" shell setprop debug.hwui.drawing_enabled 1 # на этом образе обычный интерфейс по умолчанию не рисуется
shot() { # имя, пауза, дополнительные параметры запуска
  pgrep -f qemu-system > /dev/null || { echo "$1: эмулятор упал"; return; }
  local name=$1 wait=$2; shift 2
  timeout 20 "$adb" shell am force-stop az.gilavar.app; timeout 20 "$adb" logcat -c
  timeout 60 "$adb" shell am start -W -n az.gilavar.app/.MainActivity "$@" | grep -i "status\|time"
  for i in $(seq 60); do timeout 20 "$adb" logcat -d -s Gilavar | grep -q "${until_:-ready}\|Не " && break; sleep 2; done
  sleep "$wait"
  timeout 30 "$adb" logcat -d > "$out/$name.log"
  for i in 1 2 3 4 5; do # программная графика медленная, снимок экрана может не дождаться кадра
    timeout 60 "$adb" exec-out screencap -p > "$out/$name.png" && [ -s "$out/$name.png" ] && break
    echo "снимок $name: попытка $i не удалась"; sleep 5; timeout 60 "$adb" wait-for-device
  done
  echo "== $name"; grep "Gilavar\|FATAL\|Fatal signal\|ilament\|AndroidRuntime" "$out/$name.log" | grep -v " fps " | tail -25
  grep " fps " "$out/$name.log" | tail -2
}
set +e
# программная видеокарта рисует кадр секундами, поэтому для снимков сцена замирает после нескольких кадров
until_=still
shot satin 3 --ez still true
shot velvet 3 --ez still true --ez velvet true
shot face 3 --ez still true --ez face true
shot full 3 --ez still true --ei level 2
until_=ready
shot live 50
# настоящее касание кнопки «Другое платье», затем замер скорости целиком
"$adb" shell input tap 120 882; sleep 15
"$adb" logcat -d -s Gilavar | grep "платье" || echo "касание не дошло"
until_="bench Оставил"
shot bench 5 --ez bench true
"$adb" logcat -d -s Gilavar | grep "bench"
set -e
grep -q "Gilavar.*still" "$out/satin.log"
! grep -q "FATAL EXCEPTION\|Fatal signal" "$out"/*.log
[ -s "$out/satin.png" ]
