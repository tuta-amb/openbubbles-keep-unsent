#!/usr/bin/env python3
"""Emit the compact Java index from CLDR English annotations JSON (Unicode License v3)."""
import json
import sys

source = json.load(open(sys.argv[1], encoding='utf-8'))
annotations = source['annotations']['annotations']
rows = []
for glyph, fields in sorted(annotations.items()):
    terms = list(dict.fromkeys(fields.get('tts', []) + fields.get('default', [])))
    if terms and not any(c in glyph for c in '\n\t'):
        rows.append(glyph + '\t' + ' '.join(terms).replace('\t', ' ').replace('\n', ' ') + '\n')
print('''package lol.stag.ob.runtime;

// Generated from Unicode CLDR 48.2 English annotations. See third-party/UNICODE-LICENSE.txt.
// Regenerate with scripts/generate-emoji-index.py. Do not edit by hand.
final class EmojiNames {
    private EmojiNames() {}
    static final String[] DATA = {''')
for start in range(0, len(rows), 120):
    print('        ' + json.dumps(''.join(rows[start:start + 120]), ensure_ascii=False) + ',')
print('    };\n}')
