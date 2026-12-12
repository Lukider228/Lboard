#!/usr/bin/env python3
"""
Слова для поиска эмодзи: из аннотаций CLDR (Unicode, свободная лицензия) на русском, украинском
и английском. Пишет assets/emoji-kw.txt: "эмодзи<TAB>слово|слово|...", названия (tts) первыми.
Запуск: python3 tools/emoji.py <папка с ru.json uk.json en.json из cldr-annotations-full>
"""
import json, os, sys

src = sys.argv[1]
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'assets', 'emoji-kw.txt')
words, order = {}, []
for lang in ('ru', 'uk', 'en'):
    ann = json.load(open(os.path.join(src, lang + '.json'), encoding='utf-8'))['annotations']['annotations']
    for e, v in ann.items():
        if e not in words:
            words[e] = []
            order.append(e)
        for w in v.get('tts', []) + v.get('default', []):
            w = w.strip().lower().replace('|', ' ')
            if w and w not in words[e]:
                words[e].append(w)
with open(out, 'w', encoding='utf-8') as f:
    for e in order:
        if words[e]:
            f.write(e + '\t' + '|'.join(words[e]) + '\n')
print('эмодзи', len(order), '->', out)
