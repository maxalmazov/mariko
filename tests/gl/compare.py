#!/usr/bin/env python3
"""Draws the cases in Chrome (WebGL compiles GLSL ES 1.00, the language of the app's shaders) and compares the pixels."""
import json, sys
from playwright.sync_api import sync_playwright

JS = r"""
(text) => {
  const data = JSON.parse(text);
  const cv = document.createElement('canvas'); cv.width = cv.height = 256;
  const gl = cv.getContext('webgl', {antialias: false, preserveDrawingBuffer: true, premultipliedAlpha: true});
  if (!gl) return {error: 'no webgl'};
  const progs = {};
  for (const [n, [vs, fs0]] of Object.entries(data.shaders)) {
    // a browser has no camera textures; comments must be ASCII there
    const clean = s => s.replace('#extension GL_OES_EGL_image_external : require\n', '').replace('samplerExternalOES', 'sampler2D').replace(/\/\/[^\n]*/g, '');
    const p = gl.createProgram();
    for (const [t, s] of [[gl.VERTEX_SHADER, vs], [gl.FRAGMENT_SHADER, fs0]]) {
      const h = gl.createShader(t); gl.shaderSource(h, clean(s)); gl.compileShader(h);
      if (!gl.getShaderParameter(h, gl.COMPILE_STATUS)) return {error: n + ': ' + gl.getShaderInfoLog(h)};
      gl.attachShader(p, h);
    }
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) return {error: n + ': ' + gl.getProgramInfoLog(p)};
    const types = {};
    for (let i = 0; i < gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i++) { const u = gl.getActiveUniform(p, i); types[u.name] = u.type; }
    progs[n] = {p, types};
  }
  const buf = (a) => { const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(a), gl.STATIC_DRAW); return b; };
  const pos = buf([-1,-1,1,-1,-1,1,1,1]), tc = buf([0,0,1,0,0,1,1,1]);
  const tex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, tex);
  for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.NEAREST], [gl.TEXTURE_MAG_FILTER, gl.NEAREST], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
  const res = [];
  for (const c of data.cases) {
    const {p, types} = progs[c.prog];
    gl.useProgram(p);
    const px = new Uint8Array(c.tw * c.th * 4);
    for (let y = 0; y < c.th; y++) for (let x = 0; x < c.tw; x++) {
      const v = c.tex[(c.topFirst ? y : c.th - 1 - y) * c.tw + x], o = (y * c.tw + x) * 4;
      px[o] = v >> 16 & 255; px[o+1] = v >> 8 & 255; px[o+2] = v & 255; px[o+3] = 255;
    }
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, c.tw, c.th, 0, gl.RGBA, gl.UNSIGNED_BYTE, px);
    gl.viewport(0, 0, c.w, c.h); gl.clearColor(0, 0, 0, 1); gl.clear(gl.COLOR_BUFFER_BIT);
    const all = Object.assign({uMVP: c.mvp, uTexM: c.texM, uAspect: [1]}, c.u);
    for (const [n, v] of Object.entries(all)) {
      const l = gl.getUniformLocation(p, n); if (!l) continue;
      const t = types[n];
      if (t === gl.INT || t === gl.SAMPLER_2D) gl.uniform1i(l, v[0]);
      else if (t === gl.FLOAT) gl.uniform1f(l, v[0]);
      else if (t === gl.FLOAT_VEC2) gl.uniform2fv(l, v);
      else if (t === gl.FLOAT_VEC3) gl.uniform3fv(l, v);
      else if (t === gl.FLOAT_VEC4) gl.uniform4fv(l, v);
      else if (t === gl.FLOAT_MAT4) gl.uniformMatrix4fv(l, false, v);
    }
    for (const [n, b] of [['aPos', pos], ['aTex', tc]]) { const l = gl.getAttribLocation(p, n); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l, 2, gl.FLOAT, false, 8, 0); }
    if (c.prog === 'window') { gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); } else gl.disable(gl.BLEND);
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    const got = new Uint8Array(c.w * c.h * 4); gl.readPixels(0, 0, c.w, c.h, gl.RGBA, gl.UNSIGNED_BYTE, got);
    let worst = 0, bad = 0, n = 0, at = '';
    for (let y = 0; y < c.h; y++) for (let x = 0; x < c.w; x++) {
      const w = c.want[y * c.w + x]; if (w === 0) continue;
      const o = ((c.h - 1 - y) * c.w + x) * 4; n++;
      const d = Math.max(Math.abs(got[o] - (w >> 16 & 255)), Math.abs(got[o+1] - (w >> 8 & 255)), Math.abs(got[o+2] - (w & 255)));
      if (d > 2) bad++;
      if (d > worst) { worst = d; at = x + ',' + y + ' got ' + [got[o], got[o+1], got[o+2]] + ' want ' + [w >> 16 & 255, w >> 8 & 255, w & 255]; }
    }
    res.push({name: c.name, worst, bad, n, at});
  }
  return {res, renderer: gl.getParameter(gl.VERSION), error: gl.getError() ? 'gl error' : null};
}
"""

data = json.load(open(sys.argv[1], encoding='utf-8'))
STEP = 150
with sync_playwright() as p:
    b = p.chromium.launch(channel='chrome', args=['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--no-sandbox'])
    page, r = b.new_page(), {'res': []}
    for i in range(0, len(data['cases']), STEP):   # as text and in portions: large arguments are slow
        q = page.evaluate(JS, json.dumps({'shaders': data['shaders'], 'cases': data['cases'][i:i + STEP]}))
        if q.get('error'):
            r['error'] = q['error']
            break
        r['res'] += q['res']
        r['renderer'] = q['renderer']
    b.close()
if r.get('error'):
    sys.exit('FAIL ' + r['error'])
bad = [c for c in r['res'] if c['bad']]
print(f"{r['renderer']}: {len(r['res'])} cases, {sum(c['n'] for c in r['res'])} pixels, largest difference {max(c['worst'] for c in r['res'])} of 255")
for c in bad[:20]:
    print('FAIL', c['name'], '-', c['bad'], 'of', c['n'], 'pixels, worst', c['worst'], 'at', c['at'])
print(f'failed {len(bad)}')
sys.exit(1 if bad else 0)
