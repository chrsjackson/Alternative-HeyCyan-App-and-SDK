# JieLi firmware tools (EyeVue)

Read-only helpers for looking inside the EyeVue glasses' Bluetooth-chip firmware (`.ufw`).
Nothing here talks to the glasses or writes a flashable image.

## Getting the image

The glasses cannot be read back over BLE: JieLi RCSP OTA (`JieliRcsp.kt`) only lets the
glasses pull an image from the phone. The vendor's update server is public and anonymous
(see `android/CyanBridge/docs/OTA_FIRMWARE_SOURCES.md`), so the official image for a model
can be fetched directly:

```
MODEL=S3XXXX   # the model code CyanBridge or the EyeVue app shows for the glasses
curl -s "https://platform.eyevue-glass.com/api/app/ota/getNewOtaPackage?deviceVersion=0.0.0&code=$MODEL"
# then download data.ble.OtaPackage.otaArray (or bluetoothUrl), an *.aliyuncs.com .ufw
```

Asking with `deviceVersion=0.0.0` returns the newest package for the model. It matches the
glasses only if they already run that version.

## Inspecting

```
python3 -I ufw_tool.py inspect firmware.ufw
python3 -I ufw_tool.py extract firmware.ufw out_dir/
```

`inspect` lists every JLFS file entry whose header CRC-16/XMODEM checks out, plain or after
JieLi's CrcDecode cipher, checks each file's data CRC, marks audio files, and points at a
`tone.idx` (`TIDX`) table and strings such as `tone` or `shutter`. `extract` writes those files
out. A 1.8 MB image takes a few seconds.

Format notes come from the public JieLi research at kagaimiq/jielie (`datafmt/jlfs`,
`datafmt/newfw`, `misc/cipher`).
