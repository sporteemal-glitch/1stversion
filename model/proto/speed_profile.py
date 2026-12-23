import numpy as np,sys
for fn in sys.argv[1:]:
    t,x,y,d=np.loadtxt(fn,delimiter=',',skiprows=1).T
    m=d>5; t,x,y,d=t[m],x[m],y[m],d[m]; t=t-t[0]
    # monotonic check
    bad=np.sum(np.diff(d)<-3); print(fn,"pts",len(d),"backsteps>3mm",bad,"max d",d.max().round(0))
    out=[]
    for c in [60,150,250,330,450,600,800,1000,1200,1400,1600]:
        w=np.abs(d-c)<70
        if w.sum()<8: continue
        p=np.polyfit(t[w],d[w],2); tc=np.interp(c,d,t); v=np.polyval(np.polyder(p),tc)/1000
        r=np.std(d[w]-np.polyval(p,t[w]))
        out.append(f"{c}mm:{v:.2f}(rms{r:.1f})")
    print("  speed", " ".join(out))
    for lo,hi in [(20,330),(330,800),(800,1600)]:
        w=(d>lo)&(d<hi)
        if w.sum()>8:
            p=np.polyfit(t[w],d[w],2); print(f"  decel {lo}-{hi}: {-2*p[0]/1000:.2f} m/s2")
