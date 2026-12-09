#!/usr/bin/env python3
"""Prépare des variantes entières de formats simples, sans exécuter de code du site.

Les formes non comprises sont ignorées, jamais corrigées approximativement.
La référence d'origine reste associée à toutes ses variantes.
"""
import ast
import hashlib
import json
import pathlib
import random
import re
import collections
from fractions import Fraction

ROOT = pathlib.Path(__file__).resolve().parent.parent / 'Content'
OUT = ROOT / 'variants'
OUT.mkdir(exist_ok=True)
FIELDS = ('enonce', 'reponse', 'choix', 'aide', 'correction')
TYPES = {'qcm', 'qcm-multiple', 'vrai-faux', 'nombre', 'completer', 'ordre', 'associer'}
class Unsupported(Exception): pass

def calc(expr, env):
    if len(expr) > 4096 or not re.fullmatch(r'[a-zA-Z0-9+*\/().\-\s]+', expr): raise Unsupported()
    try: tree = ast.parse(expr, mode='eval')
    except (SyntaxError, RecursionError): raise Unsupported()
    def visit(n, depth=0):
        if depth > 200: raise Unsupported()
        if isinstance(n, ast.Constant) and type(n.value) in (int,float): v = Fraction(str(n.value))
        elif isinstance(n, ast.Name) and n.id in env: v = Fraction(env[n.id])
        elif isinstance(n, ast.UnaryOp) and isinstance(n.op, (ast.UAdd, ast.USub)):
            v = visit(n.operand,depth+1); v = v if isinstance(n.op, ast.UAdd) else -v
        elif isinstance(n, ast.BinOp) and isinstance(n.op, (ast.Add, ast.Sub, ast.Mult, ast.Div)):
            a,b = visit(n.left,depth+1),visit(n.right,depth+1)
            if isinstance(n.op, ast.Add): v = a+b
            elif isinstance(n.op, ast.Sub): v = a-b
            elif isinstance(n.op, ast.Mult): v = a*b
            else:
                if b == 0: raise Unsupported()
                v = a/b
        else: raise Unsupported()
        if abs(v)>10**18 or abs(v.numerator)>10**50 or v.denominator>10**30: raise Unsupported()
        return v
    return visit(tree.body)

def format_value(value):
    # Le site arrondit à neuf décimales, puis affiche une virgule et un moins typographique.
    scaled = (Fraction(value) * 1_000_000_000 + Fraction(1,2)).__floor__()
    sign = '−' if scaled < 0 else ''
    scaled = abs(scaled); integer, decimal = divmod(scaled, 1_000_000_000)
    return sign + str(integer) + ((',' + f'{decimal:09d}'.rstrip('0')) if decimal else '')

def vars_for(defs, rng):
    env = {}
    for part in re.split(r'[;\n]+',defs):
        if not part.strip(): continue
        m=re.fullmatch(r'\s*([a-zA-Z]|forme)\s*=\s*(.*?)\s*',part)
        if not m: raise Unsupported()
        name, val=m.groups()
        r=re.fullmatch(r'(-?\d+)\s*\.\.\s*(-?\d+)',val)
        if r:
            lo,hi=map(int,r.groups())
            if hi<lo or hi-lo>100000 or max(abs(lo),abs(hi))>1_000_000: raise Unsupported()
            env[name]=rng.randint(lo,hi)
        elif '|' in val:
            values=val.split('|')
            if not values or any(not re.fullmatch(r'\s*-?\d+\s*',x) for x in values): raise Unsupported()
            env[name]=int(rng.choice(values).strip())
        else: env[name]=calc(val.replace(',', '.'),env)
    return env

def render(s,env, allow_brackets=False):
    if '[[forme' in s:
        if 'forme' not in env or Fraction(env['forme']).denominator != 1: raise Unsupported()
        selected=int(env['forme'])
        def select_block(match):
            pieces = re.split(r'\[\[forme\s+(\d+)\]\]', match.group(0)[:-len('[[/forme]]')])
            for i in range(1, len(pieces), 2):
                if int(pieces[i]) == selected:
                    return pieces[i + 1].removeprefix('\n').removesuffix('\n')
            return ''
        s=re.sub(r'\[\[forme\s+\d+\]\][\s\S]*?\[\[/forme\]\]', select_block, s)
        if '[[forme' in s or '[[/forme]]' in s: raise Unsupported()
    if any(x in s for x in ('$', '<', '\\')) or ('[' in s and not allow_brackets): raise Unsupported()
    def replace(m):
        n=calc(m.group(1).replace(',', '.'),env)
        return format_value(n)
    result=re.sub(r'\{([^{}]+)\}',replace,s)
    if '{' in result or '}' in result: raise Unsupported()
    return result

def numeric(s):
    x=re.sub(r'[\s\u00a0\u202f()%€]','',s)
    x=re.sub(r'°C?$','',x).replace('−','-').replace('–','-').replace(',','.')
    return re.fullmatch(r'[+-]?[0-9]+(?:\.[0-9]+)?',x) is not None

def valid(e):
    opts=[x.strip() for x in e['choix'].split('|') if x.strip()]
    ans=[x.strip() for x in e['reponse'].split('|') if x.strip()]
    kind=e['type'].lower()
    if kind=='qcm':return len(opts)>=2 and len(opts)==len(set(opts)) and opts.count(e['reponse'].strip())==1
    if kind=='qcm-multiple':return len(opts)>=2 and len(opts)==len(set(opts)) and bool(ans) and len(ans)==len(set(ans)) and all(a in opts for a in ans)
    if kind=='vrai-faux':return bool(opts) and len(opts)==len(ans) and all(a.upper()[0] in 'VF' for a in ans)
    if kind=='ordre': return len(opts)>=2 and len(opts)==len(set(opts)) and all(not x.startswith('~') for x in opts)
    if kind=='associer':
        pairs=[re.split(r'->|→', x, maxsplit=1) for x in opts]
        return len(pairs)>=2 and all(len(x)==2 and all(y.strip() for y in x) for x in pairs) and len({x[0].strip() for x in pairs})==len(pairs) and len({x[1].strip() for x in pairs})==len(pairs)
    if kind=='completer':
        body=e['choix']
        if '|' in body or not re.search(r'\[[^\[\]]+\]',body): return False
        matches=list(re.finditer(r'\[([^\[\]]+)\]',body))
        remaining=re.sub(r'\[[^\[\]]+\]','',body)
        if '[' in remaining or ']' in remaining:return False
        for m in matches:
            entry=m.group(1).strip()
            if ';' in entry:
                options=[x.strip() for x in entry.split(';')]
                if any(not x for x in options) or sum(x.startswith('*') for x in options)!=1:return False
            elif re.fullmatch(r'f\s*:\s*[−-]?\d+\s*/\s*[−-]?\d+', entry, flags=re.I):
                numerator, denominator = re.split(r'/', entry.split(':', 1)[1])
                if abs(int(numerator.strip().replace('−','-'))) > 1_000_000_000 or not 0 < abs(int(denominator.strip().replace('−','-'))) <= 1_000_000_000: return False
            elif not numeric(entry) and not re.fullmatch(r"[A-Za-zÀ-ÿœŒ '’ -]{5,}",entry):return False
        return True
    if kind=='nombre':return numeric(e['reponse']) and (not e['tolerance'] or (numeric(e['tolerance']) and float(e['tolerance'].replace(',','.'))>=0))
    return False

def variants(e):
    if e['type'].lower() not in TYPES or not e['variables'] or e['figure']: return []
    if e['image'] and (not re.fullmatch(r'[A-Za-z0-9_.-]+\.png',e['image']) or not (ROOT/'images'/e['image']).is_file()): return []
    if any('[image]' in e[k] for k in FIELDS): return []
    seed=int(hashlib.sha256(json.dumps(e,sort_keys=True,ensure_ascii=False).encode()).hexdigest()[:16],16)
    rng=random.Random(seed); generated=[]; seen=set()
    for _ in range(32):
        try:
            env=vars_for(e['variables'],rng)
            out={k:render(e[k],env, allow_brackets=e['type'].lower() in {'completer','ordre','associer'}) for k in FIELDS}
            item=dict(e,**out); item['variables']=''
            if not valid(item): continue
            signature=json.dumps(out,sort_keys=True,ensure_ascii=False)
            if signature in seen: continue
            seen.add(signature); generated.append(out)
            if len(generated)==8: break
        except (Unsupported, ValueError, OverflowError): continue
    return generated

def main():
    counts=collections.Counter(); size=0
    for source in sorted((ROOT/'exercices').glob('*.json')):
        rows=json.loads(source.read_text(encoding='utf-8'))['exercices']; out={}
        for idx,e in enumerate(rows):
            v=variants(e)
            if v: out[str(idx)]=v; counts[e['type']]+=1
        p=OUT/source.name
        if out:
            p.write_text(json.dumps(out,ensure_ascii=False,separators=(',',':')),encoding='utf-8');size+=p.stat().st_size
        elif p.exists():p.unlink()
    print('Exercices aléatoires compatibles :',dict(counts),'; taille des variantes :',size,'octets')

if __name__ == '__main__':main()
