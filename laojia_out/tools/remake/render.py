"""usage: render.py <workdir> still t1,t2,.. | render.py <workdir> part i n out.mp4"""
import sys,os,json,math,subprocess,numpy as np,cv2
from PIL import Image,ImageDraw,ImageFont,ImageFilter
from story import *; from timeline import reveals,first
cv2.setNumThreads(1); os.chdir(sys.argv[1])
FPS,W,H=60,1080,1920; tm=json.load(open('time.json')); T=tm['T']; Sg=tm['segs']; R=reveals(Sg,T)
INK=np.array([13,15,16],np.float32); CREAM=(247,240,226); AMB=(255,196,92); TEAL=(140,226,196)
ease=lambda x:(lambda u:u*u*u*(u*(6*u-15)+10))(min(1,max(0,x)))
ramp=lambda t,a,b:ease((t-a)/(b-a))
win=lambda t,a,b,c,d:ramp(t,a,b)*(1-ramp(t,c,d))
# ---------- pictures
def sharpen(im,s,k): return cv2.addWeighted(im,1+k,cv2.GaussianBlur(im,(0,0),s),-k,0)
def load():
    n=cv2.cvtColor(cv2.imread('new.jpg'),cv2.COLOR_BGR2RGB); hsv=cv2.cvtColor(n,cv2.COLOR_RGB2HSV).astype(np.float32)
    hsv[...,1]=np.clip(hsv[...,1]*1.14,0,255); hsv[...,2]=255*(np.clip(hsv[...,2]/255,0,1)**.9); n=sharpen(cv2.cvtColor(hsv.astype(np.uint8),cv2.COLOR_HSV2RGB),1.6,.35)
    o=cv2.imread('warp.png',-1); g=o[...,0]; a=(o[...,3]>0).astype(np.uint8)*255
    g=cv2.addWeighted(g,.6,cv2.createCLAHE(1.8,(10,7)).apply(g),.4,0); g=sharpen(g,1.6,.5).astype(np.float32)/255
    g=np.clip((g-.07)/.88,0,1); g=g*.82+.18*g*g*(3-2*g); o=np.stack([g*232+16,g*224+16,g*206+17],-1).clip(0,255).astype(np.uint8)
    def feather(m): m=cv2.erode(cv2.copyMakeBorder(m,1,1,1,1,cv2.BORDER_CONSTANT,value=0),np.ones((3,3))); return cv2.GaussianBlur(cv2.erode(m,np.ones((61,61))),(0,0),28)[1:-1,1:-1]
    return n,o,feather(np.full(g.shape,255,np.uint8)),feather(a)
NEW,OLD,MN,MO=load()
# ---------- camera
s=Sg; K=[(0,'start',0),(s['hook']['subs'][1][0]-.2,'start',.02)]
K+=[(s['hook']['b']+.5,'wide',0),(s['intro']['b']+.25,'wide',.05)]
for p in PLACES: K+=[(first(s,p)['a']+.15,p,0),((s[p+'_new']['b']+.35),p,.09)]
K+=[(s['end1']['a']+1.6,ENDCAM[0],0),(T,ENDCAM[1],.05)]
def cam(t):
    for (t0,a,za),(t1,b,zb) in zip(K,K[1:]):
        if t<=t1:
            A,B=CAM[a],CAM[b]
            if a==b:   # slow push-in while we look around
                u=(t-t0)/(t1-t0); e=u*u*(3-2*u)*.35+u*.65; z=za+(zb-za)*e
                return A[0],A[1],A[2]*(1-z),A[3]+2*e,A[4]*(1-1.3*e)
            u=ease((t-t0)/(t1-t0)); wa=A[2]*(1-za); wb=B[2]*(1-zb); d=math.hypot(A[0]-B[0],A[1]-B[1])
            hop=max(0,math.log((d*.75+max(wa,wb)*.6)/max(wa,wb)))*math.sin(math.pi*u); w=math.exp(math.log(wa)*(1-u)+math.log(wb)*u+hop)
            # move the centre in step with the zoom so nothing seems to skid
            bump=math.sin(math.pi*u); return A[0]+(B[0]-A[0])*u,A[1]+(B[1]-A[1])*u,(w if {a,b}&{'wide','west'} or w<900 else 900+320*math.tanh((w-900)/320)),(A[3]+2)*(1-u)+B[3]*u+(11*bump if not {a,b}&{'wide','west'} else 7*bump),A[4]*-.3*(1-u)+B[4]*u
    return (*CAM['wide'][:2],CAM['wide'][2]*.95,0,0)
def pt(M,p): q=M@np.array([p[0],p[1],1.]); return q[:2]/q[2]
def homog(c,fix=False):
    cx,cy,w,p,y=c; w0,p0,y0=w,p,y; k=W/w; f=2300.; p,y=math.radians(p),math.radians(y); hh=960/k
    if fix: cy=min(max(cy,hh*.985),2727-hh*.985) if hh<1363 else 1363
    M=np.array([[1,0,-cx],[0,1,-cy],[0,0,1.]]); S=np.array([[k*math.cos(y),-k*math.sin(y),0],[k*math.sin(y),k*math.cos(y),0],[0,0,1]])
    Pm=np.array([[f,0,0],[0,f*math.cos(p),0],[0,-math.sin(p),f]]); C=np.array([[1,0,W/2],[0,1,H/2],[0,0,1.]])
    for _ in range(8 if fix else 0):   # keep every corner of the shot on the map
        I=np.linalg.inv(C@Pm@S@np.array([[1,0,-cx],[0,1,-cy],[0,0,1.]])); q=[pt(I,z) for z in((0,0),(W,0),(0,H),(W,H))]
        up=max(0,45-min(q[0][1],q[1][1])); dn=max(0,max(q[2][1],q[3][1])-2682)
        if up and dn: break
        cy+=up-dn; cx+=max(0,45-min(z[0] for z in q))-max(0,max(z[0] for z in q)-4050)
    return (cx,cy,w0,p0,y0) if fix else C@Pm@S@np.array([[1,0,-cx],[0,1,-cy],[0,0,1.]])
def _path():   # corrected camera path, smoothed so no correction is felt
    c=np.array([homog(cam(i/FPS),True) for i in range(int(T*FPS)+2)]); c[:,2]=np.log(c[:,2]); g=np.exp(-.5*(np.arange(-36,37)/11)**2); g/=g.sum()
    c=np.stack([np.convolve(np.pad(v,36,'edge'),g,'valid') for v in c.T],1); c[:,2]=np.exp(c[:,2]); return c
PATH=_path()
def camera(t): return homog(PATH[min(len(PATH)-1,int(round(t*FPS)))])
def warp(im,M,m=False): return cv2.warpPerspective(im,M,(W,H),flags=cv2.INTER_LINEAR if m else cv2.INTER_CUBIC,borderMode=cv2.BORDER_CONSTANT if m else cv2.BORDER_REPLICATE)
# ---------- outlines
def resample(p,closed,n=140):
    p=np.array(p+[p[0]] if closed else p,np.float64)
    q=np.concatenate([np.repeat(p[:1],2,0),p,np.repeat(p[-1:],2,0)]) if not closed else np.concatenate([p[-3:-1],p,p[1:3]])
    o=[]
    for i in range(2,len(q)-3):   # Catmull-Rom
        a,b,c_,d=q[i-1:i+3]; u=np.linspace(0,1,24,endpoint=False)[:,None]; o.append(.5*(2*b+(c_-a)*u+(2*a-5*b+4*c_-d)*u**2+(3*b-a-3*c_+d)*u**3))
    o=np.concatenate(o+[p[-1:]]); L=np.concatenate([[0],np.cumsum(np.hypot(*np.diff(o,axis=0).T))]); u=np.linspace(0,L[-1],n)
    return np.stack([np.interp(u,L,o[:,0]),np.interp(u,L,o[:,1])],1)
LN={p:[(c,col,resample(a,c),resample(b,c)) for c,col,a,b in v] for p,v in OUT.items()}
def draw_lines(img,M,t,p,age):
    if p=='end': a0,z,gap=s['end2']['subs'][0][0]-.1,s['ask']['a']+.2,.45
    else: a0,z,gap=first(s,p)['subs'][LINEAT.get(p,-1)][0]-.35,s[p+'_new']['b']+.15,.3
    fade=1-ramp(t,z,z+.45)
    if t<a0 or fade<=0: return
    for j,(cl,col,oa,na) in enumerate(LN[p]):
        g=ramp(t,a0+j*gap,a0+1.5+j*gap)
        if g<=0: continue
        P=na+(oa-na)*age; P=P[:max(2,int(len(P)*g))]; h=np.c_[P,np.ones(len(P))]@M.T; q=(h[:,:2]/h[:,2:]*16).round().astype(np.int32).reshape(-1,1,2)
        x0,y0=np.maximum((q.min((0,1))/16).astype(int)-40,0); x1,y1=np.minimum((q.max((0,1))/16).astype(int)+40,[W,H])
        if x1<=x0 or y1<=y0: continue
        roi=img[y0:y1,x0:x1]; m=np.zeros(roi.shape[:2],np.uint8); q2=q-np.array([x0,y0])*16
        cv2.polylines(m,[q2],False,255,22,cv2.LINE_AA,4); glow=cv2.GaussianBlur(m,(0,0),9).astype(np.float32)/255
        m2=np.zeros_like(m); cv2.polylines(m2,[q2],False,255,13,cv2.LINE_AA,4); m3=np.zeros_like(m); cv2.polylines(m3,[q2],False,255,6,cv2.LINE_AA,4)
        r=roi.astype(np.float32); r*=(1-.45*fade*cv2.GaussianBlur(m2,(0,0),3).astype(np.float32)/255)[...,None]
        r+=(np.array(col,np.float32)-r)*(glow*.38*fade)[...,None]; r+=(np.array(col,np.float32)*.5+127-r)*(m3.astype(np.float32)/255*fade)[...,None]
        if g<1:
            hx,hy=(q2[-1,0]/16).astype(int); d=np.zeros_like(m); cv2.circle(d,(int(hx),int(hy)),9,255,-1,cv2.LINE_AA); r+=(255-r)*(cv2.GaussianBlur(d,(0,0),3).astype(np.float32)/255)[...,None]
        img[y0:y1,x0:x1]=np.clip(r,0,255)
# ---------- text
F=lambda n,k:ImageFont.truetype(f'fonts/{k}.ttf',n)
def tile(txt,n,k,col,track=0,sh=.7):
    f=F(n,k); wd=[f.getlength(c) for c in txt]; w=int(sum(wd)+track*(len(txt)-1))+60; h=int(n*1.5)+40; im=Image.new('L',(w,h)); d=ImageDraw.Draw(im); x=30
    for c,q in zip(txt,wd): d.text((x,20),c,font=f,fill=255); x+=q+track
    a=np.array(im,np.float32)/255; b=np.array(im.filter(ImageFilter.GaussianBlur(7)),np.float32)/255; b=np.clip(b*1.5,0,1)*sh
    al=a+b*(1-a); rgb=np.array(col,np.float32)*(a/np.maximum(al,1e-4))[...,None]; return rgb,al
def put(img,tl,x,y,o=1.,clip=None):
    if o<=.004: return
    rgb,al=tl; h,w=al.shape; x,y=int(round(x)),int(round(y)); X0,Y0,X1,Y1=max(0,x),max(0,y),min(W,x+w),min(H,y+h)
    if X1<=X0 or Y1<=Y0: return
    a=(al[Y0-y:Y1-y,X0-x:X1-x]*o)[...,None]
    if clip is not None: a=a*clip[Y0-y:Y1-y,None,None]
    r=img[Y0:Y1,X0:X1]; r[:]=np.clip(r*(1-a)+rgb[Y0-y:Y1-y,X0-x:X1-x]*a,0,255)
DG={c:[tile(d,150,'serif',c) for d in '0123456789'] for c in(AMB,TEAL)}; DW=F(150,'serif').getlength('0')
PLACE=tile('周宁县·狮城镇',36,'sans',CREAM,5); WM=tile('@福建小皮蛋',34,'sans',(255,255,255),1,.35)
TT={p:tile(v,74,'serif',CREAM,6) for p,v in TITLE.items()}; HK=[tile('周宁县狮城镇',104,'serif',CREAM,8)]
SUB=[(a,b,tile(x,56,'sans',(255,255,255),2,.95)) for k in s for a,b,x in s[k]['subs']]
SUB=[(a,min(b+.35,SUB[i+1][0]) if i+1<len(SUB) else b+.8,x) for i,(a,b,x) in enumerate(SUB)]
def year(img,yv,mix,o):
    """odometer digits"""
    x=96; y=236
    for i in range(4):
        p=10**(3-i); v=yv/p; base=math.floor(v+1e-6); fr=0.
        low=(yv%p)/p if p>1 else yv%1; th=1-1/p if p>1 else 0
        if p>1: fr=max(0,(low-th)/(1-th)); fr=ease(fr) 
        else: fr=low
        h=DG[AMB][0][1].shape[0]; yy=np.arange(h); clip=np.clip((yy-30)/26,0,1)*np.clip((h-30-yy)/26,0,1)
        for dgt,off in((int(base)%10,-fr),((int(base)+1)%10,1-fr)):
            if abs(off)>=.999: continue
            tl0,tl1=DG[TEAL][dgt],DG[AMB][dgt]; tl=(tl0[0]*(1-mix)+tl1[0]*mix,tl0[1]*(1-mix)+tl1[1]*mix); d=int(round(off*h*.62)); c=np.roll(clip,-d) if d else clip
            if d>0: c[-d:]=0
            elif d<0: c[:-d]=0
            put(img,tl,x+i*(DW+2)-30,y+d,o,c)
    put(img,PLACE,x-26,y+190,o)
yy,xx=np.mgrid[0:H,0:W].astype(np.float32); VG=1-.34*np.clip((np.hypot((xx-W/2)/(W*.78),(yy-H/2)/(H*.62))-.45)/.75,0,1)**1.6
VG*=1-.50*np.clip(1-yy/520,0,1)**1.5; VG*=1-.66*np.exp(-((yy-1395)/250)**2)*np.exp(-((xx-W/2)/520)**4)-.35*np.clip((yy-1560)/360,0,1); VG=VG[...,None]
gr=np.random.default_rng(5); GR=[cv2.GaussianBlur(gr.standard_normal((H+64,W+64)).astype(np.float32),(0,0),.9)*11 for _ in range(5)]
def frame(t):
    M=camera(t); age=0.; act=None
    for r in R:
        if t>=r[1]: age=float(r[2])
        elif t>=r[0]: act=r
    def pic(old):
        a=warp(OLD if old else NEW,M).astype(np.float32); m=warp(MO if old else MN,M,True).astype(np.float32)[...,None]/255; a=a*m+INK*(1-m)
        if old: i=int(t*24); a+=GR[i%5][i*13%64:i*13%64+H,i*29%64:i*29%64+W,None]
        return a
    morph=age; rim=None
    if act:
        u=(t-act[0])/(act[1]-act[0]); e=u*u*(3-2*u); x0,y0=pt(M,act[3]); far=max(math.hypot(x0-X,y0-Y) for X in(0,W) for Y in(0,H)); rad=e*(far+160)-40
        D=np.hypot(xx-x0,yy-y0); D+=10*min(1,max(0,rad)/700)*np.sin(np.arctan2(yy-y0,xx-x0)*7+t*2); k=np.clip((rad-D)/46+.5,0,1)[...,None]
        A,B=(pic(0),pic(1)) if act[2] else (pic(1),pic(0)); img=A*(1-k)+B*k; morph=age+(act[2]-age)*ease(min(1,u*1.6))
        rm=np.exp(-((D-rad)/20)**2)*min(1,(1-u)*3)*.75+np.exp(-((D-rad)/75)**2)*.22*min(1,(1-u)*3); img+=(np.array((255,214,140) if act[2] else (190,245,225),np.float32)-img)*rm[...,None]; ym=ease(u)
    else: img=pic(age>.5)
    img*=VG; np.clip(img,0,255,img)
    for p in LN: draw_lines(img,M,t,p,morph)
    yv=2025-51*(age if not act else age+(act[2]-age)*ease(u)); mix=age if not act else age+(act[2]-age)*e
    year(img,yv,mix,ramp(t,.1,.6))
    a,b=s['hook']['subs'][HOOKTITLE][0]-.1,s['intro']['a']+.9; o=win(t,a,a+.5,b,b+.6); put(img,HK[0],(W-HK[0][1].shape[1])/2,800-14*ramp(t,a,b),o)
    for i,p in enumerate(TITLE):
        a=first(s,p)['a']-.25; b=s[p+'_new']['b']+.1; o=win(t,a,a+.55,b,b+.45)
        if o>0:
            tl=TT[p]; w=tl[1].shape[1]; put(img,tl,(W-w)/2,1196+18*(1-ramp(t,a,a+.6)),o); L=int(150*ramp(t,a+.1,a+.9)); y=1328
            img[y:y+4,W//2-L:W//2+L]+=(np.array(AMB)-img[y:y+4,W//2-L:W//2+L])*o*.95
    for a,b,tl in SUB:
        o=win(t,a-.08,a+.12,b-.12,b)
        if o>0: put(img,tl,(W-tl[1].shape[1])/2,1352,o)
    ph=(t%28)/28; side=ramp(ph,.44,.54)-ramp(ph,.94,1.); put(img,WM,W-110-WM[1].shape[1]+(200-W+WM[1].shape[1])*side,640,.40*ramp(t,.6,1.5))
    img*=ramp(t,-.35,.25)*(1-ramp(t,T-.9,T)); return np.clip(img,0,255).astype(np.uint8)
if sys.argv[2]=='still':
    ts=[float(x) for x in sys.argv[3].split(',')]; ims=[cv2.resize(frame(t),(450,800),interpolation=cv2.INTER_AREA) for t in ts]
    n=min(5,len(ims)); ims+=[ims[0]*0]*(-len(ims)%n); cv2.imwrite(sys.argv[4],cv2.cvtColor(np.vstack([np.hstack(ims[i:i+n]) for i in range(0,len(ims),n)]),cv2.COLOR_RGB2BGR))
else:
    i,n=int(sys.argv[3]),int(sys.argv[4]); N=int(T*FPS); a,b=N*i//n,N*(i+1)//n
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r',str(FPS),'-i','-','-c:v','libx264','-threads','1','-preset','veryfast','-crf','12','-pix_fmt','yuv420p','-colorspace','bt709',sys.argv[5]],stdin=subprocess.PIPE)
    for f in range(a,b): p.stdin.write(frame(f/FPS).tobytes())
    p.stdin.close(); sys.exit(p.wait())
