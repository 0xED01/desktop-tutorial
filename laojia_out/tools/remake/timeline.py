"""When the year changes, and where the change spreads from."""
from story import OUT,CAM
FOC=dict(cross=(2366,1310),field=(2205,1780),pond=(1790,540),farm=(2760,1560))
def reveals(s,T):
    """(start, end, target age 1=1974 0=2025, centre)"""
    r=[(s['hook']['subs'][1][0]-.1,s['hook']['subs'][1][0]+1.9,1,FOC['cross'])]
    for p in('cross','field','pond','farm'):
        a=s[p+'_new']['a']; r.append((a-.35,a+1.15,0,FOC[p]))
        if p!='farm':
            b=s[p+'_new']['b']+.35; r.append((b,b+1.2,1,FOC[p]))   # back to 1974 as we take off
    b=s['farm_new']['b']+.35; r.append((b,b+1.2,1,FOC['farm']))
    e=s['end1']; r.append((e['subs'][1][0]-.1,e['subs'][2][1]+.2,0,FOC['cross']))
    k=s['ask']['subs'][2][0]; r.append((k-.1,k+1.8,1,FOC['cross']))
    return r
