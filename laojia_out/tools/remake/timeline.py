"""When the year changes, and where the change spreads from."""
from story import PLACES,FOC,HOME,ENDFOC
def first(s,p): return s.get(p+'_old',s[p+'_new'])
def reveals(s,T):
    """(start, end, target age 1=1974 0=2025, centre)"""
    h=s['hook']['subs'][1][0]; r=[(h-.1,h+1.9,1,HOME)]
    for i,p in enumerate(PLACES):
        n=s[p+'_new']
        if p+'_old' in s: r.append((n['a']-.35,n['a']+1.15,0,FOC[p]))
        if i==len(PLACES)-1 or PLACES[i+1]+'_old' in s: b=n['b']+.35; r.append((b,b+1.2,1,FOC[p]))  # back to 1974 as we take off
    e=s['end1']['subs']; r.append((e[1][0]-.1,e[2][1]+.2,0,ENDFOC))
    k=s['ask']['subs'][-1][0]; r.append((k-.1,k+1.8,1,HOME)); return r
