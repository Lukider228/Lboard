#!/usr/bin/env python3
"""
Словари Lboard из частотных списков hermitdave/FrequencyWords 2018 (MIT, по субтитрам).

  assets/<язык>.txt       основной список: подсказки и исправления, "слово число" по частоте.
                          Слова те же, что были (45 и 35 тысяч), добавлены только числа.
  assets/<язык>-more.txt  остальные настоящие слова, встреченные от 10 раз, "слово число" по алфавиту.
                          Их клавиатура не переделывает в похожее частое слово ("вводе" не станет "воде"),
                          если это не явная опечатка ("помошь", "recieve" исправляются: см. Dict.suggest).

Запуск: python3 tools/dict.py <папка с ru_full.txt, en_full.txt, uk_full.txt> [--only-uk]
"""
import os, re, sys

src = sys.argv[1]
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'assets')
PAT = {'ru': re.compile(r'^[а-яё]+(-[а-яё]+)*$'), 'en': re.compile(r"^[a-z]+('[a-z]+)?$")}
MIN = 10

def ukrainian(src):
    """Украинский: свежий список из uk_full. Русские слова из субтитров ("что", "он", "мне") выкидываются:
    без букв і ї є ґ и апострофа слово остаётся, только если в украинских субтитрах оно встречается
    чаще, чем 1,8 доли от русских (общие "я", "не", "так" около 1, чисто русские "что", "ты" около 2,5)."""
    def load(lang):
        d = {}
        with open(os.path.join(src, lang + '_full.txt'), encoding='utf-8') as f:
            for line in f:
                w, _, c = line.rstrip('\n').rpartition(' ')
                if w:
                    d[w] = d.get(w, 0) + int(c)
        return d
    uk, ru = load('uk'), load('ru')
    tu, tr = float(sum(uk.values())), float(sum(ru.values()))
    pat = re.compile(r"^[а-щьюяєіїґ]+(['-][а-щьюяєіїґ]+)*$")
    good = []
    for w, c in uk.items():
        w2 = w.replace('’', "'")
        if not pat.match(w2):
            continue
        if not re.search(r"[іїєґ']", w2) and ru.get(w2, 0) / tr > 1.8 * c / tu:
            continue
        good.append((w2, c))
    good.sort(key=lambda x: -x[1])
    main = [x for x in good if x[1] >= 3][:40000]
    names = set(w for w, _ in main)
    more = sorted((w, c) for w, c in good if c >= 3 and w not in names)
    with open(os.path.join(root, 'uk.txt'), 'w', encoding='utf-8') as out:
        for w, c in main:
            out.write('%s %d\n' % (w, c))
    with open(os.path.join(root, 'uk-more.txt'), 'w', encoding='utf-8') as out:
        for w, c in more:
            out.write('%s %d\n' % (w, c))
    print('uk основной', len(main), 'ещё', len(more))

if os.path.exists(os.path.join(src, 'uk_full.txt')):
    ukrainian(src)

for lang in ('ru', 'en'):
    if '--only-uk' in sys.argv:
        break
    counts = {}
    with open(os.path.join(src, lang + '_full.txt'), encoding='utf-8') as f:
        for line in f:
            w, _, c = line.rstrip('\n').rpartition(' ')
            if not w:
                continue
            counts[w] = counts.get(w, 0) + int(c)
    main_path = os.path.join(root, lang + '.txt')
    words = [l.split()[0] for l in open(main_path, encoding='utf-8') if l.strip()]
    with open(main_path, 'w', encoding='utf-8') as out:
        for w in words:
            out.write('%s %d\n' % (w, max(1, counts.get(w, 1))))
    have = set(words)
    more = sorted(w for w, c in counts.items() if c >= MIN and w not in have and PAT[lang].match(w))
    with open(os.path.join(root, lang + '-more.txt'), 'w', encoding='utf-8') as out:
        for w in more:
            out.write('%s %d\n' % (w, counts[w]))
    print(lang, 'основной', len(words), 'ещё', len(more))
