"""Generate the forwarding table: python3 generate.py names.txt gl.xml out_dir

names.txt lists every function that GLA or Apple exports. LWJGL drops a whole GL version when one function is missing."""
import re,sys
import xml.etree.ElementTree as ET
names=[l.strip()[1:] for l in open(sys.argv[1]) if l.strip()]; out=sys.argv[3]
F={}
for c in ET.parse(sys.argv[2]).getroot().find('commands').findall('command'):
    p=c.find('proto'); n=p.find('name').text; ps=[]
    for q in c.findall('param'):
        t=''.join(q.itertext()).strip(); nm=q.find('name').text; ps.append((t[:t.rindex(nm)].strip(),nm,q.get('len')))
    F[n]=(''.join(p.itertext()).replace(n,'').strip(),ps)
SIZE={'GLboolean':1,'GLbyte':1,'GLubyte':1,'GLchar':1,'GLshort':2,'GLushort':2,'GLhalf':2,'GLhalfNV':2,'GLint64':8,'GLuint64':8,'GLint64EXT':8,'GLuint64EXT':8,'GLintptr':8,'GLsizeiptr':8,'GLintptrARB':8,'GLsizeiptrARB':8,'GLsync':8,'GLdouble':8,'GLclampd':8,'GLhandleARB':8}
FP={'GLfloat','GLdouble','GLclampf','GLclampd'}
# In a core context these pointers are offsets into bound buffers.
OFFSET=re.compile(r'^gl(Draw(Range)?Elements|DrawArraysIndirect|MultiDraw(Arrays|Elements)Indirect|VertexAttribI?L?Pointer|VertexAttrib[IL]Pointer)')
SYNC={'glFinish','glDebugMessageCallback','glShaderSource'}
PIXELS={'glTexImage1D','glTexImage2D','glTexImage3D','glTexSubImage1D','glTexSubImage2D','glTexSubImage3D','glTextureSubImage1D','glTextureSubImage2D','glTextureSubImage3D'}
def base(t): return re.sub(r'\b(const|struct)\b|\*','',t).strip()
def places(ps):
    """AAPCS64 with Apple's packed stack: where each argument lives"""
    x=d=st=0; r=[]
    for t,_,_ in ps:
        ptr='*' in t; b=base(t); s=8 if ptr else SIZE.get(b,4)
        if not ptr and b in FP:
            if d<8: r.append(('d',d,s)); d+=1; continue
        elif x<8: r.append(('x',x,s)); x+=1; continue
        st=(st+s-1)//s*s; r.append(('s',st,s)); st+=s
    return r,(st+15)//16*16
def read(pl):
    k,i,s=pl
    return f'(int64_t)(int32_t)f->x[{i}]' if k=='x' and s==4 else f'(int64_t)f->x[{i}]' if k=='x' else f'(int64_t)*(int{s*8}_t*)(st+{i})'
# The registry leaves these sizes open.
LEN={'glNamedBufferSubData':'size','glNamedBufferData':'size','glNamedBufferStorage':'size','glBufferStorage':'size','glClearNamedFramebufferfv':'COMPSIZE(buffer)','glClearNamedFramebufferiv':'COMPSIZE(buffer)','glClearNamedFramebufferuiv':'COMPSIZE(buffer)',
 'glClearTexImage':'16','glClearBufferData':'16','glClearNamedBufferData':'16','glClearBufferSubData':'16','glClearNamedBufferSubData':'16'}
UNIFORM=re.compile(r'^gl(Program)?Uniform(Matrix)?(\d)(?:x(\d))?(f|i|ui)(v)?$')
ATTACH=re.compile(r'^gl(Named)?Framebuffer(Texture|Renderbuffer|DrawBuffer|ReadBuffer|Parameter)|^gl(Draw|Read)Buffer')
READS={'glReadPixels','glGetTexImage','glGetTextureImage'}
OWN={'glFenceSync','glClientWaitSync','glWaitSync','glDeleteSync','glGetSynciv','glIsSync'}
RESIZE=re.compile(r'^gl(Compressed)?(Copy)?(Tex|Texture|MultiTex)(ure)?(Image|Storage|View|Buffer)|^glCopyTex(ture)?Image|EGLImage|TexPageCommitment')
rows=[];copy=[];stats={}
for i,n in enumerate(names):
    kind='SYNC'; stack=64
    if n in F:
        ret,ps=F[n]; pl,stack=places(ps); ptrs=[k for k,p in enumerate(ps) if '*' in p[0]]
        idx={p[1]:k for k,p in enumerate(ps)}
        if n in PIXELS: kind='PIXELS'
        elif ret=='void' and n not in SYNC:
            if not ptrs or OFFSET.match(n): kind='ASYNC'
            elif all(ps[k][0].startswith('const') for k in ptrs):
                parts=[]
                for k in ptrs:
                    t,pn,ln=ps[k]; ln=LEN.get(n,ln); b=base(t); el=8 if t.count('*')>1 else SIZE.get(b,1 if b in('void','GLvoid') else 4)
                    m=re.fullmatch(r'COMPSIZE\((\w+)\)',ln or '')
                    if m and m[1]=='pname': e=f'param_count({read(pl[idx["pname"]])})' if 'Parameter' in n and ('Tex' in n or 'Sampler' in n) else None
                    elif m and m[1]=='buffer': e=f'clear_count({read(pl[idx["buffer"]])})'
                    elif m and m[1] in idx: e=read(pl[idx[m[1]]])
                    elif ln and re.fullmatch(r'\w+(\*\d+)?',ln) and (ln.split('*')[0] in idx or ln.isdigit()):
                        v,_,c=ln.partition('*'); e=(v if v.isdigit() else read(pl[idx[v]]))+(f'*{c}' if c else '')
                    else: e=None
                    if e is None or pl[k][0]!='x': parts=None; break
                    parts.append((pl[k][1],f'({e})*{el}'))
                if parts and len(parts)<=4 and 'String' not in n and 'Source' not in n and 'Label' not in n and n not in('glObjectLabel','glNamedStringARB'):
                    kind='COPY'
                    copy.append(f'case {i}: /* {n} */ '+' '.join(f'p[{j}]=(Part){{{r},{e}}};' for j,(r,e) in enumerate(parts))+f' return {len(parts)};')
    m=UNIFORM.match(n); u=0
    if m: u=int(m[3])*(int(m[4] or m[3]) if m[2] else 1)|(32 if m[1] else 0)|(64 if m[6] else 0)|(128 if m[2] else 0)|(256 if m[5]!='f' else 0)
    if n in READS: kind='READS'
    stats[kind]=stats.get(kind,0)+1
    rows.append(f'{{"{n}",{kind},{stack},{int(bool(RESIZE.search(n)))},{int(bool(ATTACH.match(n)))},{u}}}')
print(stats)
open(out+'/table.h','w').write('#define FUNCTIONS %d\nstatic const Info info[FUNCTIONS]={\n'%len(names)+',\n'.join(rows)+'\n};\n'+'\n'.join('enum{F_%s=%d};'%(n,i) for i,n in enumerate(names))
 +'\nstatic int copy_parts(uint32_t id,const Frame*f,const uint8_t*st,Part*p){switch(id){\n'+'\n'.join(copy)+'\n}return 0;}\n')
o=['.text']
for i,n in enumerate(names):
  if n not in OWN: o+=[f'.globl _{n}','.p2align 2',f'_{n}:',f' mov w16,#{i}',' b _glt_entry']
open(out+'/stubs.s','w').write('\n'.join(o)+'\n')
