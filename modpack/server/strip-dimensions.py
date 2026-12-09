#!/usr/bin/env python3
"""ワールドの level.dat から、もう入っていない MOD のディメンションを外す。

    sudo python3 strip-dimensions.py <world フォルダ> <ディメンションID> [...]
    例: sudo python3 strip-dimensions.py world mythicbotany:alfheim aster_risk:lunar_realm

MOD を外したあと「Missing tag ... / Failed to load datapacks」で起動しないときに使う。
level.dat は level.dat.before-strip に、ディメンションのフォルダは world/removed-dimensions/ に退避する。
"""
# minimal NBT reader/writer (big-endian, gzip)
def rd(f,t):
    if t==1: return ('b',struct.unpack('>b',f.read(1))[0])
    if t==2: return ('h',struct.unpack('>h',f.read(2))[0])
    if t==3: return ('i',struct.unpack('>i',f.read(4))[0])
    if t==4: return ('q',struct.unpack('>q',f.read(8))[0])
    if t==5: return ('f',struct.unpack('>f',f.read(4))[0])
    if t==6: return ('d',struct.unpack('>d',f.read(8))[0])
    if t==7: n=struct.unpack('>i',f.read(4))[0]; return ('B',f.read(n))
    if t==8: n=struct.unpack('>H',f.read(2))[0]; return ('s',f.read(n))
    if t==9:
        et=f.read(1)[0]; n=struct.unpack('>i',f.read(4))[0]; return ('L',et,[rd(f,et) for _ in range(n)])
    if t==10:
        d=[]
        while True:
            tt=f.read(1)[0]
            if tt==0: return ('C',d)
            nl=struct.unpack('>H',f.read(2))[0]; name=f.read(nl); d.append((tt,name,rd(f,tt)))
    if t==11: n=struct.unpack('>i',f.read(4))[0]; return ('I',f.read(4*n),n)
    if t==12: n=struct.unpack('>i',f.read(4))[0]; return ('Q',f.read(8*n),n)
    raise ValueError(t)
def wr(o,t,v):
    k=v[0]
    if k=='b': o.write(struct.pack('>b',v[1]))
    elif k=='h': o.write(struct.pack('>h',v[1]))
    elif k=='i': o.write(struct.pack('>i',v[1]))
    elif k=='q': o.write(struct.pack('>q',v[1]))
    elif k=='f': o.write(struct.pack('>f',v[1]))
    elif k=='d': o.write(struct.pack('>d',v[1]))
    elif k=='B': o.write(struct.pack('>i',len(v[1]))+v[1])
    elif k=='s': o.write(struct.pack('>H',len(v[1]))+v[1])
    elif k=='L':
        o.write(bytes([v[1]])+struct.pack('>i',len(v[2])))
        for e in v[2]: wr(o,v[1],e)
    elif k=='C':
        for tt,name,val in v[1]:
            o.write(bytes([tt])+struct.pack('>H',len(name))+name); wr(o,tt,val)
        o.write(b'\0')
    elif k=='I': o.write(struct.pack('>i',v[2])+v[1])
    elif k=='Q': o.write(struct.pack('>i',v[2])+v[1])
import gzip, struct

def load(p):
    f=gzip.open(p,'rb'); t=f.read(1)[0]; nl=struct.unpack('>H',f.read(2))[0]; name=f.read(nl); return t,name,rd(f,t)
def save(p,root):
    import io; o=io.BytesIO(); t,name,v=root; o.write(bytes([t])+struct.pack('>H',len(name))+name); wr(o,t,v)
    with gzip.open(p,'wb') as g: g.write(o.getvalue())
def get(c,key):
    for tt,name,val in c[1]:
        if name==key.encode(): return val

def main():
    import os, shutil, sys
    world, drop = sys.argv[1], sys.argv[2:]
    if not drop:
        sys.exit(__doc__)
    p = os.path.join(world, 'level.dat')
    r = load(p)
    tmp = p + '.roundtrip'
    save(tmp, r)
    if load(tmp) != r:
        sys.exit('level.dat を正しく読み書きできないので中止します')
    os.remove(tmp)
    dims = get(get(get(r[2], 'Data'), 'WorldGenSettings'), 'dimensions')
    names = [n.decode() for _, n, _ in dims[1]]
    print('今のディメンション:', names)
    missing = [d for d in drop if d not in names]
    if missing:
        print('level.dat に無いので無視:', missing)
    dims[1][:] = [e for e in dims[1] if e[1].decode() not in drop]
    shutil.copy2(p, p + '.before-strip')
    save(p, r)
    for d in drop:
        ns, path = d.split(':', 1)
        src = os.path.join(world, 'dimensions', ns, path)
        if os.path.isdir(src):
            dst = os.path.join(world, 'removed-dimensions', ns, path)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.move(src, dst)
            print('退避:', src, '->', dst)
    print('残り:', [n.decode() for _, n, _ in dims[1]])

if __name__ == '__main__':
    main()
