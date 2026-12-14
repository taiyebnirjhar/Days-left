#!/usr/bin/env python3
"""Lucide SVG (ISC licence) -> Android VectorDrawable. usage: build_icons.py <lucide icons dir> <res/drawable dir> name..."""
import sys, re, xml.etree.ElementTree as ET
src, out, names = sys.argv[1], sys.argv[2], sys.argv[3:]
def f(v): return ('%g' % float(v))
def conv(e):
    t = e.tag.split('}')[1]; a = e.attrib
    if t == 'path': return a['d']
    if t == 'circle':
        cx, cy, r = float(a['cx']), float(a['cy']), float(a['r'])
        return 'M%g,%ga%g,%g 0 1,0 %g,0a%g,%g 0 1,0 %g,0' % (cx-r, cy, r, r, 2*r, r, r, -2*r)
    if t == 'ellipse':
        cx, cy, rx, ry = [float(a[k]) for k in ('cx','cy','rx','ry')]
        return 'M%g,%ga%g,%g 0 1,0 %g,0a%g,%g 0 1,0 %g,0' % (cx-rx, cy, rx, ry, 2*rx, rx, ry, -2*rx)
    if t == 'line': return 'M%s,%sL%s,%s' % (a['x1'], a['y1'], a['x2'], a['y2'])
    if t in ('polyline', 'polygon'):
        p = re.findall(r'-?[\d.]+', a['points']); pts = list(zip(p[0::2], p[1::2]))
        d = 'M' + 'L'.join('%s,%s' % q for q in pts)
        return d + ('z' if t == 'polygon' else '')
    if t == 'rect':
        x, y, w, h = [float(a.get(k, 0)) for k in ('x','y','width','height')]
        rx = float(a.get('rx', a.get('ry', 0))); ry = float(a.get('ry', rx))
        if rx == 0: return 'M%g,%gh%gv%gh%gz' % (x, y, w, h, -w)
        return ('M%g,%gh%ga%g,%g 0 0 1 %g,%gv%ga%g,%g 0 0 1 %g,%gh%ga%g,%g 0 0 1 %g,%gv%ga%g,%g 0 0 1 %g,%gz'
                % (x+rx, y, w-2*rx, rx, ry, rx, ry, h-2*ry, rx, ry, -rx, ry, -(w-2*rx), rx, ry, -rx, -ry, -(h-2*ry), rx, ry, rx, -ry))
    raise SystemExit('unsupported ' + t)
for n in names:
    root = ET.parse('%s/%s.svg' % (src, n)).getroot()
    paths = [conv(e) for e in root.iter() if e is not root and e.tag.split('}')[1] in ('path','circle','ellipse','line','polyline','polygon','rect')]
    x = ['<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">']
    for d in paths:
        x.append('  <path android:pathData="%s" android:strokeColor="#FF000000" android:strokeWidth="2" android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>' % d)
    x.append('</vector>')
    open('%s/ic_l_%s.xml' % (out, n.replace('-', '_')), 'w').write('\n'.join(x) + '\n')
