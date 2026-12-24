"""Narration (with word timings), timeline and score. usage: sound.py <workdir>"""
import sys,os,json,ssl,asyncio,subprocess,wave,struct,re,numpy as np
from story import *
W=sys.argv[1]; os.chdir(W); SR=44100
import edge_tts, edge_tts.communicate as c
c.SSL_CTX=ssl.create_default_context(cafile='/root/.ccr/ca-bundle.crt')  # verify against the proxy CA bundle
async def say(i,t):
    if os.path.exists(f'vo/{i}.json') and json.load(open(f'vo/{i}.json'))['t']==t: return
    for k in range(6):
        try:
            a=b'';w=[]
            async for m in edge_tts.Communicate(t,VOICE,rate=RATE,boundary='WordBoundary').stream():
                if m['type']=='audio': a+=m['data']
                elif m['type']=='WordBoundary': w.append((m['offset']/1e7,m['duration']/1e7,m['text']))
            if a and w: break
        except Exception as e: print(i,k,e)
        await asyncio.sleep(2+2*k)
    open(f'vo/{i}.mp3','wb').write(a); json.dump(dict(t=t,w=w),open(f'vo/{i}.json','w'),ensure_ascii=False)
    subprocess.run(['ffmpeg','-v','error','-y','-i',f'vo/{i}.mp3','-ar',str(SR),'-ac','1',f'vo/{i}.wav'],check=True)
async def allv():
    s=asyncio.Semaphore(3)
    async def g(i,t):
        async with s: await say(i,t)
    await asyncio.gather(*[g(i,t) for i,t,_ in VO])
asyncio.run(allv())
def rd(p):
    w=wave.open(p); return np.frombuffer(w.readframes(w.getnframes()),np.int16).astype(np.float32)/32768
t=.7; segs={}; clips=[]
for i,txt,gap in VO:
    a=rd(f'vo/{i}.wav'); w=json.load(open(f'vo/{i}.json'))['w']; lead=w[0][0]; end=w[-1][0]+w[-1][1]
    a=a[int(max(0,lead-.04)*SR):int((end+.12)*SR)].copy(); n=int(.04*SR); a[-n:]*=np.linspace(1,0,n)
    # phrases: split on punctuation, timed from the word boundaries
    ph=[p for p in re.split('[，。？！]',txt) if p]; k=0; subs=[]
    for p in ph:
        got='';s0=None
        while k<len(w) and len(got)<len(p):
            if s0 is None: s0=w[k][0]
            got+=re.sub('[，。？！]','',w[k][2]); e0=w[k][0]+w[k][1]; k+=1
        subs.append((round(t+s0-lead,3),round(t+e0-lead,3),p))
    segs[i]=dict(a=t,b=t+end-lead,subs=subs); clips.append((t,a)); t+=end-lead+gap
    if i in('intro','cross_new','field_new','pond_new'): t+=1.0   # room for the flight to the next place
T=t; json.dump(dict(T=T,segs=segs),open('time.json','w'),ensure_ascii=False,indent=0)
# ---- score: original, piano + strings + harp, D major pentatonic colours, 70 bpm
TPQ=480; bpm=70; bar=4*60/bpm; nb=int(np.ceil(T/bar))
ch=[(38,[62,66,69]),(37,[61,64,69]),(35,[59,62,66]),(42,[57,61,66]),(43,[59,62,67]),(42,[57,62,66]),(40,[59,64,67]),(45,[57,61,64])]
mel={2:[(0,74,2),(2,76,1),(3,78,1)],3:[(0,76,3),(3,73,1)],4:[(0,74,2),(2,71,2)],5:[(0,69,4)],6:[(0,71,2),(2,74,1),(3,76,1)],7:[(0,78,2),(2,74,2)],8:[(0,76,3),(3,79,1)],9:[(0,76,4)],
     10:[(0,81,2),(2,78,1),(3,76,1)],11:[(0,76,2),(2,73,2)],12:[(0,74,2),(2,78,2)],13:[(0,73,4)],14:[(0,79,2),(2,78,1),(3,74,1)],15:[(0,76,2),(2,74,2)],16:[(0,71,2),(2,76,2)],17:[(0,73,4)]}
ev=[]
def note(c,m,s,d,v): ev.append((s,1,0x90|c,m,v)); ev.append((s+d,0,0x80|c,m,0))
for b in range(nb):
    last=b>=nb-2; r,cc=ch[b%8] if not last else ch[0]; up=min(1,b/6); s=b*4
    if b==nb-1:
        for m in(38,50,57,62,66,74): note(0,m,s,4,52)
        for m in cc: note(1,m,s,4,40)
        continue
    note(0,r,s,3.9,50); note(0,r+12,s,3.9,40)
    arp=[cc[0],cc[1],cc[2],cc[1]+12,cc[2],cc[1]]
    for j in range(8 if b>1 else 4):
        st=j*.5 if b>1 else j; note(0,(arp+arp)[j],s+st+.01*(j%3),1.4,int(34+8*up+(5 if j%4==0 else 0)+(j*7%5)))
    if b>=2:
        for m in cc: note(1,m,s,4,int(34+16*up))
        note(2,r+12,s,4,int(30+14*up))
    for (o,m,d) in mel.get(b if b<18 else 2+(b-2)%16,[]):
        note(0,m,s+o+.02,d*.98,62); 
        if b>=10: note(3,m-12,s+o,d,34)
def vl(n):
    o=[n&127]; n>>=7
    while n: o.append(128|n&127); n>>=7
    return bytes(o[::-1])
trk=vl(0)+b'\xff\x51\x03'+int(6e7/bpm).to_bytes(3,'big')
for c_,p,pan,vol in((0,0,60,104),(1,48,74,78),(2,42,54,70),(3,46,80,70)):
    trk+=vl(0)+bytes([0xc0|c_,p])+vl(0)+bytes([0xb0|c_,10,pan])+vl(0)+bytes([0xb0|c_,7,vol])+vl(0)+bytes([0xb0|c_,91,80])
trk+=vl(0)+bytes([0xb0,64,0]); lt=0
for b in range(nb): ev.append((b*4+.02,2,0xb0,64,127)); ev.append((b*4+3.95,-1,0xb0,64,0))
for s,_,a,b_,v in sorted(ev):
    k=max(lt,int(s*TPQ)); trk+=vl(k-lt)+bytes([a,b_,v]); lt=k
trk+=vl(TPQ)+b'\xff\x2f\0'
open('score.mid','wb').write(b'MThd'+struct.pack('>IHHH',6,0,1,TPQ)+b'MTrk'+struct.pack('>I',len(trk))+trk)
subprocess.run('fluidsynth -ni -g 0.6 -R 1 -C 0 -o synth.reverb.room-size=0.75 -o synth.reverb.level=0.6 -r 44100 -F score.wav /usr/share/sounds/sf2/FluidR3_GM.sf2 score.mid >/dev/null 2>&1',shell=True,check=True)
w=wave.open('score.wav'); m=np.frombuffer(w.readframes(w.getnframes()),np.int16).reshape(-1,2).astype(np.float32)/32768
N=int(T*SR); m=np.pad(m,((0,max(0,N-len(m))),(0,0)))[:N]; m/=np.abs(m).max(); tt=np.arange(N)/SR
duck=np.ones(N,np.float32)
for s,a in clips:
    e=s+len(a)/SR; duck=np.minimum(duck,np.clip(1-np.minimum((tt-s+.35)/.35,(e+.5-tt)/.5),.5,1))
m*=(np.minimum(1,tt/1.2)*np.clip((T-tt)/2.2,0,1)*duck*.5)[:,None]
vo=np.zeros(N,np.float32)
for s,a in clips: i=int(s*SR); vo[i:i+len(a)]+=a[:N-i]
# soft airy whoosh at each change of year
rng=np.random.default_rng(3); fx=np.zeros((N,2),np.float32); from scipy.signal import butter,sosfilt
from timeline import reveals
for a,b,*_ in reveals(segs,T):
    n=int((b-a+.7)*SR); z=rng.standard_normal((n,2)); u=np.linspace(0,1,n)
    lo=sosfilt(butter(2,[180,700],'band',fs=SR,output='sos'),z,axis=0); hi=sosfilt(butter(2,[900,3800],'band',fs=SR,output='sos'),z,axis=0)
    env=np.sin(np.pi*u**.75)**2; y=(lo*(1-u)[:,None]*1.2+hi*(u*(1-u)*2.2)[:,None])*env[:,None]; y/=np.abs(y).max(); i=int(max(0,a-.25)*SR); y=y[:N-i]; fx[i:i+len(y)]+=y*.10
rms=np.sqrt((vo[np.abs(vo)>.01]**2).mean()); vo*=.13/rms
mix=np.stack([vo,vo],1)+m*.62+fx; mix/=max(1,np.abs(mix).max()/.97)
w=wave.open('mix.wav','wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((mix*32767).astype(np.int16).tobytes()); w.close()
print('T',round(T,1)); [print(k,round(v['a'],2),round(v['b'],2),[x[2] for x in v['subs']]) for k,v in segs.items()]
