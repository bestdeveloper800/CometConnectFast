"""Parses the LEVELS_3D constant out of the decompiled main.gd into a pickle.
Usage: python3 extract_levels.py main.gd levels.pkl"""
import re, sys, pickle
src = open(sys.argv[1]).read().split('\n')
start = next(i for i, l in enumerate(src) if l.startswith('const LEVELS_3D'))
end = next(i for i in range(start + 1, len(src)) if src[i] and src[i][0] not in '\t \n}')
body = '\n'.join(src[start:end]); body = body[body.index('{'):]
body = re.sub(r'Vector2i?\(\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*\)', r'(\1,\2)', body)
body = body.replace('&"', '"').replace('true', 'True').replace('false', 'False').replace('null', 'None')
D = eval(body, {})
pickle.dump(D, open(sys.argv[2], 'wb'))
print({m: len(v) for m, v in D.items()})
