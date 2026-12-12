# -*- coding: utf-8 -*-
"""Сверка собранного dex с настоящим Android на этом телефоне.

Ловит ту самую ошибку, на которой падала панель: метод или поле, которого
в системе нет или у которого другая сигнатура. Учитывает наследование —
иначе даёт ложную тревогу (putInt живёт в BaseBundle, getSource в
AccessibilityRecord). Дефис в sget-object и iget-object обязателен в шаблоне:
без него ссылки на поля не находятся вовсе и проверка врёт, что всё чисто.

Вызовы через this (getWindow, registerReceiver, getQsTile) в dex записаны на наш
класс, а не на android.*: раньше они не проверялись вовсе. Теперь метод нашего
класса, которого в нашем dex нет, ищется у системного родителя. Конструкторы
(<init>) тоже проверяются: прежний шаблон имени их не ловил.
"""
import subprocess, re, glob, sys

DEX = sys.argv[1]
FW = sorted(glob.glob('/root/phone/apk/fw/classes*.dex'))
PARENTS = {
 'Landroid/os/Bundle;': ['Landroid/os/BaseBundle;'],
 'Landroid/view/accessibility/AccessibilityEvent;': ['Landroid/view/accessibility/AccessibilityRecord;'],
 'Landroid/app/Activity;': ['Landroid/view/ContextThemeWrapper;','Landroid/content/ContextWrapper;','Landroid/content/Context;'],
 'Landroid/widget/Button;': ['Landroid/widget/TextView;','Landroid/view/View;'],
 'Landroid/widget/EditText;': ['Landroid/widget/TextView;','Landroid/view/View;'],
 'Landroid/widget/TextView;': ['Landroid/view/View;'],
 'Landroid/widget/ScrollView;': ['Landroid/widget/FrameLayout;','Landroid/view/ViewGroup;','Landroid/view/View;'],
 'Landroid/widget/LinearLayout;': ['Landroid/view/ViewGroup;','Landroid/view/View;'],
 'Landroid/widget/LinearLayout$LayoutParams;': ['Landroid/view/ViewGroup$MarginLayoutParams;','Landroid/view/ViewGroup$LayoutParams;'],
 'Landroid/graphics/drawable/GradientDrawable;': ['Landroid/graphics/drawable/Drawable;'],
 'Landroid/graphics/drawable/RippleDrawable;': ['Landroid/graphics/drawable/LayerDrawable;','Landroid/graphics/drawable/Drawable;'],
 'Landroid/service/quicksettings/TileService;': ['Landroid/app/Service;','Landroid/content/ContextWrapper;','Landroid/content/Context;'],
 'Landroid/accessibilityservice/AccessibilityService;': ['Landroid/app/Service;','Landroid/content/ContextWrapper;','Landroid/content/Context;'],
}

raw = subprocess.run(['dexdump','-d',DEX], capture_output=True).stdout.decode('utf-8','replace')
NAME = r'([\w$]+|<init>)'
methods = {m.groups() for m in re.finditer(
    r'invoke-[\w-]+(?:/range)? \{[^}]*\}, (Landroid/[\w/$]+;)\.' + NAME + r':(\([^)]*\)\S+)', raw)}

# Свои классы: родитель и объявленные методы. Вызов своего метода, которого у нас нет,
# унаследован от системного предка: проверяем его там.
own_super, own_defs = {}, set()
for block in raw.split('Class #')[1:]:
    m = re.search(r"Class descriptor\s*:\s*'(L[^']+;)'", block)
    sup = re.search(r"Superclass\s*:\s*'(L[^']+;)'", block)
    if not m: continue
    own_super[m.group(1)] = sup.group(1) if sup else None
    name = None
    for line in block.split('\n'):
        mm = re.match(r"\s*name\s*:\s*'([^']*)'", line)
        if mm: name = mm.group(1); continue
        mm = re.match(r"\s*type\s*:\s*'([^']*)'", line)
        if mm and name: own_defs.add((m.group(1), name, mm.group(1))); name = None
for c, n, t in {m.groups() for m in re.finditer(
        r'invoke-[\w-]+(?:/range)? \{[^}]*\}, (L(?!android/)[\w/$]+;)\.' + NAME + r':(\([^)]*\)\S+)', raw)}:
    seen = set()
    while c in own_super and (c, n, t) not in own_defs and c not in seen:
        seen.add(c); c = own_super[c]
    if c and c.startswith('Landroid/') and n != '<init>':
        methods.add((c, n, t))
fields = {m.groups() for m in re.finditer(
    r'[si](?:get|put)[\w-]* v\d+(?:, v\d+)?, (Landroid/[\w/$]+;)\.(\w+):(\S+?)(?: //|$)', raw)}

need = {c for c,_,_ in methods} | {c for c,_,_ in fields}

# Родители классов берутся из самого framework.jar (строка Superclass у каждого класса):
# раньше они жили ручным списком PARENTS, и класс, которого в нём не было (FrameLayout,
# 19.10), давал ложную тревогу на каждый унаследованный метод. Первый проход: родители
# всех нужных классов до самого верха; второй: их методы и поля.
supers = {}
def scan_supers(wanted):
    found = {}
    for dex in FW:
        out = subprocess.run(['dexdump', dex], capture_output=True).stdout.decode('utf-8', 'replace')
        for c in wanted:
            i = out.find("Class descriptor  : '%s'" % c)
            if i < 0: continue
            m = re.search(r"Superclass\s*:\s*'(L[^']+;)'", out[i:i + 600])
            found[c] = m.group(1) if m else None
    return found
pending = set(need)
while pending:
    got = scan_supers(pending)
    supers.update(got)
    for c in pending: supers.setdefault(c, None)
    pending = {s2 for s2 in got.values() if s2 and s2 not in supers and s2 != 'Ljava/lang/Object;'}
def chain(c):
    out, seen = [], set()
    while c and c not in seen and c != 'Ljava/lang/Object;':
        seen.add(c); out.append(c); c = supers.get(c) or (PARENTS.get(c) or [None])[0]
    return out
for c in list(need):
    need |= set(chain(c)) | set(PARENTS.get(c, []))

table = {}
for dex in FW:
    out = subprocess.run(['dexdump', dex], capture_output=True).stdout.decode('utf-8','replace')
    for c in list(need):
        i = out.find("Class descriptor  : '%s'" % c)
        if i < 0: continue
        j = out.find("Class descriptor", i + 10)
        body = out[i:j if j > 0 else len(out)]
        name = None
        for line in body.split('\n'):
            m = re.match(r"\s*name\s*:\s*'([^']*)'", line)
            if m: name = m.group(1); continue
            m = re.match(r"\s*type\s*:\s*'([^']*)'", line)
            if m and name:
                table.setdefault(c, set()).add((name, m.group(1)))
                name = None
        need.discard(c)
    if not need: break

def known(c, n, t):
    pool = set()
    for p in chain(c) + PARENTS.get(c, []): pool |= set(table.get(p, ()))
    return (n, t) in pool

bad  = [("метод",) + x for x in sorted(methods) if not known(*x)]
bad += [("поле",)  + x for x in sorted(fields)  if not known(*x)]
print("  методов: %d, полей: %d" % (len(methods), len(fields)))
for c, n, t in sorted(fields):
    print("    поле  %s.%s : %s" % (c.split('/')[-1][:-1], n, t))
print("  " + ("✓ всё существует в системе" if not bad else
      "✗ НЕ НАЙДЕНО:\n   " + "\n   ".join("%s %s.%s %s" % x for x in bad)))
sys.exit(1 if bad else 0)
