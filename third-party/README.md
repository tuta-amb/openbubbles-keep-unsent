# Third-party data

`EmojiNames.java` contains English annotations from [Unicode CLDR 48.2](https://github.com/unicode-org/cldr-json/blob/48.2.0/cldr-json/cldr-annotations-full/annotations/en/annotations.json), under the [Unicode License v3](UNICODE-LICENSE.txt). The rest of the patch code uses the repo's Unlicense. To update the index, run `python scripts/generate-emoji-index.py annotations.json` and write its output over `injection/src/lol/stag/ob/runtime/EmojiNames.java`.
