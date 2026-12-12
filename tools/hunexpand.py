#!/usr/bin/env python3
# Разворачивает словарь Hunspell (ru_RU) во все формы: правила SFX/PFX с условиями, перекрёстные пары.
# unmunch из hunspell-tools теряет формы с условиями в UTF-8 ("засветился", "дублирую"), поэтому свой.
# Плюс возвратные формы прошедшего времени у глаголов на -ть: "стирал" -> "стирался", "стирались" (у Лебедева
# они есть только у глаголов, записанных с -ся).
#   python3 tools/hunexpand.py ru_RU.dic ru_RU.aff > forms.txt
import sys, re
dic, aff = sys.argv[1], sys.argv[2]
rules = {'SFX': {}, 'PFX': {}}
cross = {}
lines = open(aff, encoding='utf-8').read().split('\n')
i = 0
while i < len(lines):
    p = lines[i].split()
    if len(p) >= 4 and p[0] in ('SFX', 'PFX') and p[2] in ('Y', 'N') and p[3].isdigit():
        kind, flag, n = p[0], p[1], int(p[3])
        cross[flag] = p[2] == 'Y'
        lst = rules[kind].setdefault(flag, [])
        for j in range(1, n + 1):
            q = lines[i + j].split()
            strip = '' if q[2] == '0' else q[2]
            add = '' if q[3] == '0' else q[3].split('/')[0]
            cond = q[4] if len(q) > 4 else '.'
            rx = re.compile((cond + '$') if kind == 'SFX' else ('^' + cond))
            lst.append((strip, add, rx))
        i += n + 1
        continue
    i += 1

def sfx(word, flags):
    out = []
    for f in flags:
        for strip, add, rx in rules['SFX'].get(f, ()):
            if rx.search(word) and word.endswith(strip):
                out.append((word[:len(word) - len(strip)] + add, f))
    return out

def pfx(word, flags):
    out = []
    for f in flags:
        for strip, add, rx in rules['PFX'].get(f, ()):
            if rx.search(word) and word.startswith(strip):
                out.append((add + word[len(strip):], f))
    return out

seen = set()
def emit(w):
    if w not in seen:
        seen.add(w)

for line in open(dic, encoding='utf-8').read().split('\n')[1:]:
    if not line.strip(): continue
    w, _, fl = line.partition('/')
    w = w.strip(); fl = fl.split()[0] if fl.strip() else ''
    flags = list(fl)
    emit(w)
    sf = sfx(w, flags)
    for x, _ in sf: emit(x)
    pf = pfx(w, flags)
    for x, _ in pf: emit(x)
    # перекрёстные: приставка к формам с суффиксом
    for x, f in sf:
        if not cross.get(f): continue
        for y, g in pfx(x, flags):
            if cross.get(g): emit(y)

# возвратные прошедшего: "стирал" есть, а глагол на -ть: "стирался", "стиралась", "стиралось", "стирались"
inf = {w for w in seen if w.endswith('ть')}
extra = set()
for v in inf:
    b = v[:-2]
    if b + 'л' in seen and b + 'ла' in seen and b + 'ться' not in seen:
        extra.update((b + 'лся', b + 'лась', b + 'лось', b + 'лись', b + 'ться'))
seen |= extra
sys.stdout.write('\n'.join(sorted(seen)) + '\n')
sys.stderr.write('%d форм (%d возвратных добавлено)\n' % (len(seen), len(extra)))
