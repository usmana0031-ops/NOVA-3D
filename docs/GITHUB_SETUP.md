# GitHub par daalna aur APK banana (phone / Termux se)

## 1. Repo banao
github.com par New repository -> naam `NOVA-3D` -> Private (sirf apne liye) -> Create.

## 2. Code upload (Termux)
```
pkg install git
git config --global user.name "Aap ka naam"
git config --global user.email "aap@email.com"
cd NOVA-3D-main
git init
git add .
git commit -m "NOVA 3D 0.6.1"
git branch -M main
git remote add origin https://github.com/AAP_KA_USERNAME/NOVA-3D.git
git push -u origin main
```
Password ki jagah **Personal Access Token** chalta hai: GitHub -> Settings -> Developer settings ->
Fine-grained tokens -> sirf is repo ke liye "Contents: Read and write".
**Token kisi ko (chat mein bhi) mat dena.**

## 3. APK banao
Repo -> Actions -> "Android Build" -> Run workflow. 5-10 minute baad
"nova-3d-debug-apk" artifact download karo, phone par install karo.
Agar build fail ho: Actions mein red step ka error copy karke bhejo.

## 4. Release APK (optional)
Actions -> "Release APK (manual)". Signed APK ke liye keystore banao:
```
keytool -genkeypair -v -keystore release.keystore -alias nova -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.keystore
```
Repo -> Settings -> Secrets -> Actions mein ye 4 secrets: KEYSTORE_B64, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
Keystore ki backup zaroor rakho; kho gaya to app update nahi hoga.
