# Пары слов для подсказок: что идёт следом и с какой долей. Фразы Tatoeba (CC BY 2.0 FR).
# Строка: слово<TAB>следующее:доля следующее:доля ... (доля в тысячных от всех продолжений слова), до 12.
#   python3 tools/next.py <папка с *_sentences.tsv.bz2> [<куда писать>] [--holdout]
# --holdout: каждая десятая фраза не идёт в пары, а пишется в <куда>/<язык>-held.txt для проверки.
import bz2, re, collections, sys, os
A = '/root/phone/lboard/assets/'
src = sys.argv[1]
args = [x for x in sys.argv[2:] if not x.startswith('--')]
out = args[0] if args else A
hold = '--holdout' in sys.argv
KEEP = 12
def vocab(lang):
    v = {}
    for f in (lang + '.txt', lang + '-extra.txt'):
        for line in open(A + f, encoding='utf-8'):
            p = line.split()
            if p and p[0] not in v: v[p[0]] = len(v)
    return v
TOK = {'rus': r"[а-яё]+(?:-[а-яё]+)*", 'ukr': r"[а-щьюяєіїґ']+(?:-[а-щьюяєіїґ']+)*", 'eng': r"[a-z]+(?:'[a-z]+)?"}
for code, lang in (('rus', 'ru'), ('ukr', 'uk'), ('eng', 'en')):
    v = vocab(lang); big = collections.Counter(); uni = collections.Counter()
    held = open(os.path.join(out, lang + '-held.txt'), 'w', encoding='utf-8') if hold else None
    for n, line in enumerate(bz2.open(os.path.join(src, code + '_sentences.tsv.bz2'), 'rt', encoding='utf-8')):
        t = line.rstrip('\n').split('\t')
        if len(t) < 3: continue
        if held and n % 10 == 0:
            held.write(t[2] + '\n'); continue
        # предложение режется на части по знакам: после точки и запятой связь слов рвётся
        for part in re.split(r"[.!?…;:,()\"«»—–]+", t[2].lower().replace('’', "'")):
            ws = re.findall(TOK[code], part)
            for a, b in zip(ws, ws[1:]):
                if a in v and b in v: big[(a, b)] += 1; uni[a] += 1
    nxt = collections.defaultdict(list)
    for (a, b), c in big.most_common():
        if c < 2: break
        if len(nxt[a]) < KEEP: nxt[a].append((b, c))
    firsts = sorted((a for a in nxt if uni[a] >= 3), key=lambda a: -uni[a])[:30000]
    with open(os.path.join(out, lang + '-next.txt'), 'w', encoding='utf-8') as f:
        for a in sorted(firsts):
            f.write(a + '\t' + ' '.join('%s:%d' % (b, max(1, round(1000 * c / uni[a]))) for b, c in nxt[a]) + '\n')
    if held: held.close()
    print(lang, 'пар', len(big), 'слов с продолжением', len(firsts))
