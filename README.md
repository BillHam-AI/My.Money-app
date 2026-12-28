# My.Money

Aplikasi Android pencatatan keuangan pribadi: offline, tanpa login, tanpa izin internet. Android 8.0+.

Java, tampilan Android bawaan, dan SQLite.

## Build (Ubuntu)

    sudo apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
    KS_PASS='kata-sandi-kamu' sh build.sh

`build.sh` membuat `mymoney.keystore` jika belum ada. Jangan commit file itu.
