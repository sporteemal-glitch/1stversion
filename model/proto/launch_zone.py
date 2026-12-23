"""Launch-zone tracker for a behind-the-ball oblique view (prototype, 2026-12-23 studio test).

Usage: python model/proto/launch_zone.py VIDEO SETUP_JSON  (SETUP_JSON needs markers + intrinsics.K)
"""
import cv2, numpy as np, json, sys
sys.path.insert(0,'/home/user/1stversion/model')
from putt_model.calib import detect_markers, _diag_center
FPS=240.0; BALL_R=21.335
fn, setup_fn = sys.argv[1], sys.argv[2]
S=json.load(open(setup_fn)); K=np.array(S['intrinsics']['K'],float)
cap=cv2.VideoCapture(fn); N=int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
def frame(k):
    cap.set(cv2.CAP_PROP_POS_FRAMES,k); ok,f=cap.read(); return f
# calibration from first 0.8 s
fr=[frame(k) for k in range(0,N,15)]
found,_=detect_markers(fr)
spec={m['id']:m['center_mm'] for m in S['markers']}
# use marker corners: assume each marker roughly square-on in plane; use centres for H, full PnP with corners via per-marker local frames
img=np.array([_diag_center(found[i]) for i in range(4)]); mat=np.array([spec[i] for i in range(4)],float)
obj=np.c_[mat,np.zeros(4)]
ok,rv,tv=cv2.solvePnP(obj,img,K,None,flags=cv2.SOLVEPNP_IPPE)
R,_=cv2.Rodrigues(rv); C=(-R.T@tv).ravel()
print("camera pos (mm):",C.round(0))
def px_to_plane(uv,z=BALL_R):
    d=R.T@np.linalg.inv(K)@np.array([uv[0],uv[1],1.0]); s=(z-C[2])/d[2]; return (C+s*d)[:2]
def plane_to_px(xy,z=0.0):
    p=K@(R@np.array([xy[0],xy[1],z])+tv.ravel()); return p[:2]/p[2]
def ball_px_diam(xy):
    p=plane_to_px(xy,BALL_R); dist=np.linalg.norm(np.array([xy[0],xy[1],BALL_R])-C); return 2*BALL_R*K[0,0]/dist
# brightness-normalised whiteness map
def white(f):
    hsv=cv2.cvtColor(f,cv2.COLOR_BGR2HSV).astype(np.float32)
    v=hsv[...,2]; s=hsv[...,1]
    med=np.median(v[::8,::8]); return (v/med)*(1-s/255.0)
def find_blob(f,center,rad):
    x0,y0=int(max(center[0]-rad,0)),int(max(center[1]-rad,0)); x1,y1=int(min(center[0]+rad,1920)),int(min(center[1]+rad,1080))
    w=white(f[y0:y1,x0:x1]); thr=max(1.08,1.35*float(np.median(w))); m=(w>thr).astype(np.uint8)
    n,lab,st,cen=cv2.connectedComponentsWithStats(m)
    best=None
    for i in range(1,n):
        a=st[i,4]; cx,cy=cen[i]+[x0,y0]
        if a<15: continue
        ww,hh=st[i,2],st[i,3]; asp=min(ww,hh)/max(ww,hh)
        exp=np.pi*(ball_px_diam(px_to_plane((cx,cy)))/2)**2
        r=a/exp
        if r<0.3 or r>2.2 or asp<0.5: continue
        pp=px_to_plane((cx,cy))
        if np.min(np.linalg.norm(mat-pp,axis=1))<200: continue
        # refine centre with weighted moments
        sub=w[st[i,1]:st[i,1]+hh, st[i,0]:st[i,0]+ww]*(lab[st[i,1]:st[i,1]+hh, st[i,0]:st[i,0]+ww]==i)
        yy,xx=np.mgrid[0:hh,0:ww]; tw=sub.sum()
        c=np.array([(xx*sub).sum()/tw+st[i,0]+x0,(yy*sub).sum()/tw+st[i,1]+y0])
        sc=-np.linalg.norm(c-np.array(center))
        if best is None or sc>best[0]: best=(sc,c,r)
    return None if best is None else (best[1],best[2])
# 1) rest ball: search near marker midpoint, step through time until a resting ball is present
mid=plane_to_px(mat.mean(0)); 
dets=[]
for k in range(0,N,4):
    b=find_blob(frame(k),plane_to_px([mat[:,0].min()+100,0]),300)
    dets.append((k,None if b is None else b[0]))
runs=[];cur=None
for k,c in dets:
    if c is not None and cur is not None and np.linalg.norm(c-cur[1])<2.5: cur[2]=k
    else:
        if cur is not None: runs.append(cur)
        cur=[k,c,k] if c is not None else None
if cur is not None: runs.append(cur)
runs=[r for r in runs if r[2]-r[0]>=0.08*FPS]
if runs:
    r=max(runs,key=lambda r:r[2]-r[0]); rest=(r[0],r[1],r[2])
else:
    # ball never isolated at rest (putter touching): start from the first clear detection that keeps moving away
    hits=[(k,c) for k,c in dets if c is not None]
    for a,(k,c) in enumerate(hits[:-2]):
        if np.linalg.norm(hits[a+2][1]-c)>6 and hits[a+2][0]-k<=12:
            r=[max(k-1,0),c,max(k-1,0)]; rest=(r[0],c,r[2]); print("no rest stretch; starting at first moving detection",k); break
print("rest run frames",r[0],r[2])
print("rest ball px",None if rest is None else rest[1].round(1))
# 2) find departure: last frame where ball at rest position, scanning forward in 24-frame hops then fine
k=rest[0]; last_rest=k
while k<N:
    b=find_blob(frame(k),rest[1],40)
    if b is not None and np.linalg.norm(b[0]-rest[1])<3: last_rest=k
    elif k-last_rest>48: break
    k+=12
k=last_rest
while True:
    b=find_blob(frame(k+1),rest[1],40)
    if b is None or np.linalg.norm(b[0]-rest[1])>=3: break
    k+=1
k0=k; print("last rest frame",k0,"t=%.3f s"%(k0/FPS))
# 3) track forward sequentially
cap.set(cv2.CAP_PROP_POS_FRAMES,k0); track=[]; pos=rest[1].copy(); vel=np.zeros(2)
for j in range(0,400):
    ok,f=cap.read()
    if not ok: break
    pred=pos+vel
    b=find_blob(f,pred,35+np.linalg.norm(vel))
    if b is None:
        track.append((k0+j,None)); 
        if len([t for t in track[-15:] if t[1] is None])>=15: break
        continue
    c=b[0]
    if track and track[-1][1] is not None: vel=c-track[-1][1]
    pos=c; track.append((k0+j,c))
good=[(k,c) for k,c in track if c is not None]
if 'no_rest' in globals() or True:
    # extend backwards frame by frame from the first tracked points
    (ka,ca),(kb,cb)=good[0],good[min(3,len(good)-1)]
    v=(cb-ca)/max(kb-ka,1); pos=ca.copy(); back=[]
    for k in range(ka-1,max(ka-120,0),-1):
        b=find_blob(frame(k),pos-v,25+np.linalg.norm(v))
        if b is None or np.linalg.norm(b[0]-(pos-v))>8+np.linalg.norm(v): break
        if back: v=back[-1][1]-b[0] if False else (pos-b[0])
        pos=b[0]; back.append((k,pos))
    if back: print("extended backwards",len(back),"frames")
    good=back[::-1]+good
pts=[(k,px_to_plane(c)) for k,c in good]
t=np.array([k for k,_ in pts])/FPS; xy=np.array([p for _,p in pts])
x0=xy[0]
print("tracked frames",len(pts),"last x-dist from rest %.0f mm"%np.linalg.norm(xy[-1]-x0))
d=np.linalg.norm(xy-x0,axis=1)
moving=np.where(d>4)[0]; i0=moving[0]
t_imp=t[i0-1] if i0>0 else t[0]
# use 20..500 mm segment for direction/speed
seg=(d>20)&(d<500)
A=np.c_[t[seg]-t_imp,np.ones(seg.sum())]
px=np.polyfit(t[seg]-t_imp,xy[seg,0],2); py=np.polyfit(t[seg]-t_imp,xy[seg,1],2)
# direction: line fit through positions
u,s,vt=np.linalg.svd(xy[seg]-xy[seg].mean(0)); dirv=vt[0]*np.sign(vt[0][0])
ang=np.degrees(np.arctan2(dirv[1],dirv[0]))
# speed along path vs time: fit d(t) quadratic
pd=np.polyfit(t[seg]-t_imp,d[seg],2)
v0=pd[1]; acc=2*pd[0]
res=d[seg]-np.polyval(pd,t[seg]-t_imp)
print(json.dumps({"impact_t_s":round(float(t_imp),4),"points_in_20_500mm":int(seg.sum()),
 "start_direction_deg_left_of_marker_axis":round(float(ang),2),
 "ball_speed_at_impact_mps":round(float(v0/1000),3),"decel_mps2":round(float(-acc/1000),3),
 "fit_rms_mm":round(float(np.sqrt(np.mean(res**2))),2),
 "ball_px_near":round(float(ball_px_diam(x0)),1)},indent=1))
np.savetxt(fn.replace('.mp4','_track.csv'),np.c_[t,xy,d],delimiter=',',header='t,x,y,d',comments='')
