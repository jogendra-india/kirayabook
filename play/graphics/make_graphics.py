"""Redraws the Play icon (512x512) and feature graphic (1024x500) from the launcher vector.

Run from anywhere: python play/graphics/make_graphics.py
Renders HTML with headless Edge, then fixes the PNG mode with Pillow (Play wants a 32-bit icon).
"""
import os, subprocess, pathlib
from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
FONT = (HERE.parent.parent / 'app/src/main/res/font').as_uri()
EDGE = r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
TEAL, DARK, AMBER, CREAM = '#0F766E', '#0B5A54', '#F59E0B', '#FAFAF7'

# Launcher foreground (app/src/main/res/drawable/ic_launcher_foreground.xml), 108 viewport.
ART = f'''
<path fill="{AMBER}" d="M54,28l26,20h-7v-0l-19,-14.5l-19,14.5h-7z"/>
<path fill="{CREAM}" d="M35,47l19,-14.5l19,14.5v29a3,3 0,0 1,-3 3h-32a3,3 0,0 1,-3 -3z"/>
<path fill="{TEAL}" d="M46,49h16v3h-5.4c0.8,0.9 1.3,1.9 1.6,3h3.8v3h-3.8c-0.6,3.7 -3.5,6 -7.6,6.3l8.4,9h-4.6l-8.1,-8.7v-3h2.8c2.6,0 4.4,-1.3 4.9,-3.6h-7.7v-3h7.5c-0.6,-1.8 -2.3,-3 -4.7,-3h-2.8z"/>'''

def icon_svg(px, radius=0):
    # Show the middle 80 of 108 so the art fills a flat icon, like a launcher would.
    return (f'<svg width="{px}" height="{px}" viewBox="14 14 80 80" xmlns="http://www.w3.org/2000/svg">'
            f'<rect x="14" y="14" width="80" height="80" rx="{radius}" fill="{TEAL}"/>{ART}</svg>')

HEAD = f'''<!doctype html><meta charset="utf-8"><style>
@font-face{{font-family:M;src:url({FONT}/mukta_bold.ttf);font-weight:700}}
@font-face{{font-family:M;src:url({FONT}/mukta_semibold.ttf);font-weight:600}}
@font-face{{font-family:M;src:url({FONT}/mukta_regular.ttf);font-weight:400}}
html,body{{margin:0;overflow:hidden}}</style>'''

ICON = HEAD + icon_svg(512)
FEATURE = HEAD + f'''<div style="position:relative;width:1024px;height:500px;background:{TEAL};font-family:M;overflow:hidden">
<div style="position:absolute;right:-150px;top:-200px;width:520px;height:520px;border-radius:50%;background:{DARK}"></div>
<div style="position:absolute;left:-110px;bottom:-200px;width:380px;height:380px;border-radius:50%;background:#0D6B64"></div>
<div style="position:absolute;left:80px;top:110px">{icon_svg(280, 18)}</div>
<div style="position:absolute;left:410px;top:112px;color:#fff;font-weight:700;font-size:78px;line-height:1">KirayaBook</div>
<div style="position:absolute;left:412px;top:212px;color:{AMBER};font-weight:600;font-size:46px;line-height:1.2">किरायाबुक</div>
<div style="position:absolute;left:412px;top:292px;color:#E6F4F1;font-weight:400;font-size:33px;line-height:1.4">Kiraya, rasid aur bijli ka hisaab,<br>ek app mein.</div>
</div>'''

def render(html, name, w, h, mode):
    page = HERE / f'_{name}.html'
    page.write_text(html, encoding='utf-8')
    out = HERE / f'{name}.png'
    subprocess.run([EDGE, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1',
                    f'--window-size={w},{h}', f'--screenshot={out}', page.as_uri()], check=True, capture_output=True)
    page.unlink()
    im = Image.open(out).convert(mode).crop((0, 0, w, h))
    im.save(out)
    print(out.name, im.size, im.mode, 'corner', im.getpixel((5, 5)), 'centre', im.getpixel((w // 2, h // 2)))

render(ICON, 'icon-512', 512, 512, 'RGBA')
render(FEATURE, 'feature-graphic-1024x500', 1024, 500, 'RGB')
