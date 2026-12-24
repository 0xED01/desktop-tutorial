"""Subset the two fonts to the characters an episode uses. usage: prep.py <workdir>"""
import re,subprocess,urllib.parse,sys,story
tx=''.join(sorted(set(''.join(v[1] for v in story.VO)+''.join(story.TITLE.values())+'周宁县·狮城镇0123456789年@福建小皮蛋 ')))
for f,w,o in(('Noto Serif SC',900,'serif'),('Noto Sans SC',500,'sans')):
    c=subprocess.run(['curl','-sS','-m','40',f'https://fonts.googleapis.com/css2?family={urllib.parse.quote(f)}:wght@{w}&text={urllib.parse.quote(tx)}'],capture_output=True,text=True).stdout
    subprocess.run(['curl','-sS','-m','40','-o',f'{sys.argv[1]}/fonts/{o}.ttf',re.search(r'url\((.*?)\)',c)[1]],check=True)
