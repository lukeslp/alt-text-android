# Alt Text Intelligence

A yellow raincoat might be the whole point of a photo. If the post is about the dog next to it, the coat might barely matter. I made Alt Text Intelligence so you can decide what someone needs to know before you share the picture.

Share a photo to the app, take one, paste one or pick one from your gallery. Write a description and pick a character limit. You can copy the text, share it or save it with a thumbnail in History.

If you close the app while writing, tap **Review last draft** when you reopen it. If you’ve picked a photo, the button is right above the text field. You can copy the text, discard it or use it with a photo you choose. The app keeps one manual edit on this device. It replaces that text when you type again and keeps no photo for draft recovery.

## Getting a draft

You can write by hand as soon as you open the app. There’s no account to set up.

**Gemma** works offline on compatible devices. In Settings, choose Gemma and download the 2.59 GB [model file](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/b3ca0d2f076785a8f4b2219ddbd2bdb99954eae1/gemma-4-E2B-it.litertlm) or import it from storage. The app checks the file before using it. The first draft can take a while, and some phones don’t have enough memory or GPU support. Choose Write by hand to turn it off.

**My server** lets you use another vision model. Open Settings → My server and enter the model ID and the base URL of an OpenAI-compatible Chat Completions server.

- For a provider, use its HTTPS URL and your own API key. Your provider may charge you.
- For a model running in another app on this phone, start its server first. Tap **Use a server on this phone** and adjust the port if needed. The default is `http://127.0.0.1:11434/v1`. This option works without an API key.

Tap **Save server**. When you want a draft, tap **My server** under the photo. Check the address and model before you send it.

Read the draft before you post it. Check names, any text in the picture and details that matter to your reader. Generated drafts go into History on this device. Tap Save to History to keep your edits or a description you wrote yourself.

## Privacy

You can write by hand or use an imported Gemma file without a network connection. If you choose Download, the app contacts Hugging Face for the model.

My server starts out empty. The app encrypts the connection details and API key on this phone and excludes them from Android backup. To erase them, choose **Remove server and key** in Settings.

Each time you confirm, the server gets a new JPEG without the original file metadata, instructions based on your settings and the model ID. A provider also gets the key you entered. Check how the server handles photos, even if it runs on your phone. It may forward them elsewhere.

## Android build

This edition uses the package `app.alttextstudio.android.fdroid`. It has its own history and settings. It leaves out Google Play services, ML Kit and the direct updater. There’s no built-in OCR, face counter or object labeler. The models can still try to read text in an image.

Use JDK 21 and Android SDK 36. The app runs on 64-bit Arm and x86 devices running Android 8 or later.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:assembleRelease -PtargetAbi=arm64-v8a
./gradlew :app:assembleRelease -PtargetAbi=x86_64
```

The release tasks produce unsigned APKs in the same directory. Copy the first APK before building the second one. The last digit of each release code identifies the architecture, 1 for Arm and 2 for x86.

[MIT license](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)
