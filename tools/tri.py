# Тройки слов для хвоста фразы: что идёт после двух слов и с какой долей. Фразы Tatoeba (CC BY 2.0 FR).
# Строка: слово слово<TAB>следующее:доля[:сколько] ... (доля в тысячных, до 3 продолжений, пара встречалась от 3 раз).
#   python3 tools/tri.py <папка с *_sentences.tsv.bz2> [<куда писать>] [--holdout]
import bz2, re, collections, sys, os
A = '/root/phone/lboard/assets/'
src = sys.argv[1]
args = [x for x in sys.argv[2:] if not x.startswith('--')]
out = args[0] if args else A
hold = '--holdout' in sys.argv
def vocab(lang):
    v = set()
    for f in (lang + '.txt', lang + '-extra.txt'):
        for line in open(A + f, encoding='utf-8'):
            p = line.split()
            if p: v.add(p[0])
    return v
TOK = {'rus': r"[а-яё]+(?:-[а-яё]+)*", 'ukr': r"[а-щьюяєіїґ']+(?:-[а-щьюяєіїґ']+)*", 'eng': r"[a-z]+(?:'[a-z]+)?"}
for code, lang in (('rus', 'ru'), ('ukr', 'uk'), ('eng', 'en')):
    v = vocab(lang); tri = collections.Counter(); ctx = collections.Counter()
    for n, line in enumerate(bz2.open(os.path.join(src, code + '_sentences.tsv.bz2'), 'rt', encoding='utf-8')):
        if hold and n % 10 == 0: continue          # отложенные фразы: те же, что у tools/next.py --holdout
        t = line.rstrip('\n').split('\t')
        if len(t) < 3: continue
        for part in re.split(r"[.!?…;:,()\"«»—–]+", t[2].lower().replace('’', "'")):
            ws = re.findall(TOK[code], part)
            for a, b, c in zip(ws, ws[1:], ws[2:]):
                if a in v and b in v and c in v: tri[(a, b, c)] += 1; ctx[(a, b)] += 1
    best = collections.defaultdict(list)
    for (a, b, c), k in tri.most_common():
        if k < 3: break
        if len(best[(a, b)]) < 3: best[(a, b)].append((c, k))
    with open(os.path.join(out, lang + '-tri.txt'), 'w', encoding='utf-8') as f:
        for (a, b) in sorted(best):
            f.write(a + ' ' + b + '\t' + ' '.join('%s:%d' % (c, round(1000 * k / ctx[(a, b)])) for c, k in best[(a, b)]) + '\n')
    print(lang, 'пар-начал', len(best))
