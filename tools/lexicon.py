#!/usr/bin/env python3
# Все формы русских слов (Hunspell ru_RU, Александр Лебедев, лицензия BSD) -> assets/ru-forms.bin.
#   python3 tools/lexicon.py <развёрнутый список> [<куда>]
# Список: python3 tools/hunexpand.py /usr/share/hunspell/ru_RU.dic /usr/share/hunspell/ru_RU.aff (пакет hunspell-ru).
# Формат: "LXF1", число слов, размер блока (32), число блоков, смещения блоков (int, big endian), потом блоки.
# Слово в блоке: сколько букв взять у прошлого (байт), сколько новых (байт), новые буквы по байту
# (а..я = 1..32, ё = 33, дефис = 34). Первое слово блока целиком: по нему ищется блок.
import sys, struct
src = sys.argv[1]
dst = sys.argv[2] if len(sys.argv) > 2 else 'assets/ru-forms.bin'
ABC = 'абвгдежзийклмнопрстуфхцчшщъыьэюяё-'
code = {c: i + 1 for i, c in enumerate(ABC)}
words = set()
for line in open(src, encoding='utf-8', errors='replace'):
    w = line.strip().split('/')[0].lower()
    if 2 <= len(w) <= 40 and all(c in code for c in w) and not w.startswith('-') and not w.endswith('-'):
        words.add(w)
words = sorted(words, key=lambda w: [code[c] for c in w])
B = 32
blocks, offs, pos = [], [], 0
for i in range(0, len(words), B):
    out = bytearray(); prev = ''
    for j, w in enumerate(words[i:i + B]):
        k = 0
        if j:
            while k < len(prev) and k < len(w) and prev[k] == w[k] and k < 255: k += 1
        rest = w[k:]
        out += bytes([k, len(rest)]) + bytes(code[c] for c in rest)
        prev = w
    offs.append(pos); pos += len(out); blocks.append(bytes(out))
with open(dst, 'wb') as f:
    f.write(b'LXF1' + struct.pack('>iii', len(words), B, len(offs)))
    f.write(b''.join(struct.pack('>i', o) for o in offs))
    f.write(b''.join(blocks))
print(len(words), 'слов,', pos + 16 + 4 * len(offs), 'байт')
