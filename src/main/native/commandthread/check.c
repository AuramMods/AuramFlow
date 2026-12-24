#define GL_SILENCE_DEPRECATION
#include <OpenGL/OpenGL.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <dlfcn.h>
#include <time.h>
#include <unistd.h>
typedef unsigned int U;typedef int I;typedef float F;typedef long P;
static void*L; static void*g(const char*n){void*p=dlsym(L,n);if(!p){printf("missing %s\n",n);exit(1);}return p;}
#define D(r,n,...) static r(*n)(__VA_ARGS__);
#define FN(X) X(U,glCreateShader,U)X(void,glShaderSource,U,I,const char**,const I*)X(void,glCompileShader,U)X(void,glGetShaderiv,U,U,I*)X(void,glGetShaderInfoLog,U,I,I*,char*)\
X(U,glCreateProgram,void)X(void,glAttachShader,U,U)X(void,glLinkProgram,U)X(void,glGetProgramiv,U,U,I*)X(void,glGetProgramInfoLog,U,I,I*,char*)X(void,glUseProgram,U)X(I,glGetUniformLocation,U,const char*)\
X(void,glUniform1i,I,I)X(void,glUniform4f,I,F,F,F,F)X(void,glProgramUniform1i,U,I,I)X(void,glGenTextures,I,U*)X(void,glCreateTextures,U,I,U*)X(void,glTextureStorage2D,U,I,U,I,I)X(void,glBindTexture,U,U)X(void,glBindTextureUnit,U,U)X(void,glTextureParameteri,U,U,I)\
X(void,glBindImageTexture,U,U,I,unsigned char,I,U,U)X(void,glCreateFramebuffers,I,U*)X(void,glNamedFramebufferTexture,U,U,U,I)X(void,glBindFramebuffer,U,U)X(void,glViewport,I,I,I,I)X(void,glClearColor,F,F,F,F)X(void,glClear,U)\
X(void,glCreateBuffers,I,U*)X(void,glNamedBufferStorage,U,P,const void*,U)X(void,glNamedBufferSubData,U,P,P,const void*)X(void,glBindBufferBase,U,U,U)X(void,glBindBuffer,U,U)X(void,glGenVertexArrays,I,U*)X(void,glBindVertexArray,U)X(void,glDrawArrays,U,I,I)X(void,glDrawElements,U,I,U,const void*)\
X(void,glDispatchCompute,U,U,U)X(void,glMemoryBarrier,U)X(void,glReadPixels,I,I,I,I,U,U,void*)X(void,glFinish,void)X(void,glFlush,void)X(U,glGetError,void)X(void,glGetIntegerv,U,I*)X(const char*,glGetString,U)X(void,glClearTexImage,U,I,U,U,const void*)X(void,glCopyImageSubData,U,U,I,I,I,I,U,U,I,I,I,I,I,I,I)\
X(void*,glMapNamedBufferRange,U,P,P,U)X(void,glFlushMappedNamedBufferRange,U,P,P)X(void,glMultiDrawArraysIndirect,U,const void*,I,I)X(void,glEnable,U)X(void,glDisable,U)X(void,glTextureSubImage2D,U,I,I,I,I,I,U,U,const void*)X(void,glTexSubImage2D,U,I,I,I,I,I,U,U,const void*)X(void,glPixelStorei,U,I)X(void,glUniform4fv,I,I,const F*)X(void,glMultiDrawArrays,U,const I*,const I*,I)X(void,glClearNamedFramebufferfv,U,U,I,const F*)X(void,glGenBuffers,I,U*)X(void,glDeleteBuffers,I,const U*)X(void,glBufferData,U,P,const void*,U)X(void,glVertexAttribPointer,U,I,U,unsigned char,I,const void*)X(void,glEnableVertexAttribArray,U)X(void*,glFenceSync,U,U)X(U,glClientWaitSync,void*,U,unsigned long)X(void,glDeleteSync,void*)X(void,glWaitSync,void*,U,unsigned long)X(void,glGetIntegeri_v,U,U,I*)X(unsigned char,glIsEnabled,U)X(void,glBlendFuncSeparate,U,U,U,U)X(void,glDepthMask,unsigned char)X(void,glGetBooleanv,U,unsigned char*)X(void,glActiveTexture,U)X(void,glDeleteTextures,I,const U*)X(void,glBindSampler,U,U)X(void,glColorMaski,U,unsigned char,unsigned char,unsigned char,unsigned char)X(void,glGetBooleani_v,U,U,unsigned char*)X(void,glScissor,I,I,I,I)X(void,glDeleteFramebuffers,I,const U*)X(void,glGetUniformfv,U,I,F*)X(void,glProgramUniform4fv,U,I,I,const F*)X(void,glViewportIndexedf,U,F,F,F,F)X(void,glGetFloati_v,U,U,F*)X(void,glBindBufferRange,U,U,U,P,P)X(void,glGetInteger64i_v,U,U,P*)X(U,glCheckFramebufferStatus,U)X(void,glGetNamedFramebufferAttachmentParameteriv,U,U,U,I*)X(void,glGetTexLevelParameteriv,U,I,U,I*)X(void,glGenQueries,I,U*)X(void,glBeginQuery,U,U)X(void,glEndQuery,U)X(void,glGetQueryObjectiv,U,U,I*)X(void,glGetQueryObjectui64v,U,U,unsigned long*)X(void,glBlitNamedFramebuffer,U,U,I,I,I,I,I,I,I,I,U,U)
#define DD(r,n,...) D(r,n,__VA_ARGS__)
FN(DD)
static double cpu(){struct timespec t;clock_gettime(CLOCK_THREAD_CPUTIME_ID,&t);return t.tv_sec*1e3+t.tv_nsec/1e6;}
static U sh(U k,const char*s){U x=glCreateShader(k);glShaderSource(x,1,&s,0);glCompileShader(x);I ok;glGetShaderiv(x,0x8B81,&ok);if(!ok){char b[2000]={0};glGetShaderInfoLog(x,2000,0,b);printf("shader: %s\n",b);}return x;}
static U pr(U a,U b){U p=glCreateProgram();glAttachShader(p,a);if(b)glAttachShader(p,b);glLinkProgram(p);I ok;glGetProgramiv(p,0x8B82,&ok);if(!ok){char c[2000]={0};glGetProgramInfoLog(p,2000,0,c);printf("link: %s\n",c);}return p;}
static int fails;
static void check(const char*n,U fb,int r,int gr,int b){unsigned char px[4];glBindFramebuffer(0x8D40,fb);glReadPixels(32,32,1,1,0x1908,0x1401,px);int ok=abs(px[0]-r)<4&&abs(px[1]-gr)<4&&abs(px[2]-b)<4;U e=glGetError();if(!ok||e){fails++;printf("   FAIL %-26s got %d,%d,%d want %d,%d,%d err %x\n",n,px[0],px[1],px[2],r,gr,b,e);}}
#include <pthread.h>
static CGLContextObj other;static void*volatile toOther,*volatile toMain;static volatile int relayDone,relayed;
/* Flow's presenter: waits for the renderer's fence on its own context, deletes it and hands one back. */
static void*relay(void*x){CGLSetCurrentContext(other);while(!relayDone||toOther){void*s=toOther;if(!s){usleep(20);continue;}glWaitSync(s,0,~0ul);glDeleteSync(s);void*b=glFenceSync(0x9117,0);glFlush();toOther=0;while(toMain&&!relayDone)usleep(5);toMain=b;relayed++;}CGLSetCurrentContext(0);return 0;}
static void*polled;static U firstPoll;static double pollTook,pollDone;
static double wall(void){return clock_gettime_nsec_np(CLOCK_UPTIME_RAW)/1e6;}
static void*poll(void*x){CGLSetCurrentContext(other);if(((int(*)(int,int))g("glt_realtime"))(4000,2000)!=1){fails++;puts("   FAIL realtime");}double t=wall();firstPoll=glClientWaitSync(polled,0,0);pollTook=wall()-t;while(glClientWaitSync(polled,0,0)==0x911B)usleep(100);pollDone=wall()-t;CGLSetCurrentContext(0);return 0;}
int main(int c,char**v){int mode=c>3;
  if(c<3){puts("check libauramgl.dylib libgla.dylib [thread]");return 2;}
  L=dlopen(v[1],RTLD_NOW);if(!L){puts(dlerror());return 1;}
  if(!((int(*)(const char*))dlsym(L,"glt_open"))(v[2]))return 1;
  CGLPixelFormatAttribute a[]={kCGLPFAOpenGLProfile,(CGLPixelFormatAttribute)kCGLOGLPVersion_GL4_Core,kCGLPFAAccelerated,0};
  CGLPixelFormatObj pf;GLint n;CGLContextObj x;CGLChoosePixelFormat(a,&pf,&n);CGLCreateContext(pf,0,&x);
  
  CGLSetCurrentContext(x);
#define G(r,n,...) n=g(#n);
  FN(G)
  
  const char*ver=glGetString(0x1F02);
  U tex[4],fb[4];glCreateTextures(0x0DE1,4,tex);glCreateFramebuffers(4,fb);for(int i=0;i<4;i++){glTextureStorage2D(tex[i],1,0x8058,64,64);glTextureParameteri(tex[i],0x2801,0x2600);glTextureParameteri(tex[i],0x2800,0x2600);glNamedFramebufferTexture(fb[i],0x8CE0,tex[i],0);}
  U vao;glGenVertexArrays(1,&vao);glBindVertexArray(vao);
  const char*fs="#version 460\nvoid main(){vec2 p=vec2(gl_VertexID&1,gl_VertexID>>1)*4-1;gl_Position=vec4(p,0,1);}";
  U solid=pr(sh(0x8B31,fs),sh(0x8B30,"#version 460\nlayout(location=0)uniform vec4 col;out vec4 o;void main(){o=col;}"));
  U copy=pr(sh(0x8B31,fs),sh(0x8B30,"#version 460\nlayout(binding=0)uniform sampler2D t;out vec4 o;void main(){o=texelFetch(t,ivec2(gl_FragCoord.xy),0);}"));
  U ssv=pr(sh(0x8B31,"#version 460\nlayout(std430,binding=1)buffer B{vec4 c[];};flat out vec4 q;void main(){vec2 p=vec2(gl_VertexID&1,gl_VertexID>>1)*4-1;q=c[0];gl_Position=vec4(p,0,1);}"),sh(0x8B30,"#version 460\nflat in vec4 q;out vec4 o;void main(){o=q;}"));
  U cimg=pr(sh(0x91B9,"#version 460\nlayout(local_size_x=8,local_size_y=8)in;layout(binding=0)uniform sampler2D t;layout(rgba8,binding=0)uniform writeonly image2D i;void main(){ivec2 p=ivec2(gl_GlobalInvocationID);imageStore(i,p,texelFetch(t,p,0).bgra);}"),0);
  U cbuf=pr(sh(0x91B9,"#version 460\nlayout(local_size_x=1)in;layout(location=0)uniform vec4 col;layout(std430,binding=1)buffer B{vec4 c[];};void main(){c[0]=col;}"),0);
  U ss,ubo,ind;glCreateBuffers(1,&ss);glNamedBufferStorage(ss,64,0,0x100);glCreateBuffers(1,&ubo);glNamedBufferStorage(ubo,65536,0,0x2|0x40|0x200);
  U cmd[4]={3,1,0,0};glCreateBuffers(1,&ind);glNamedBufferStorage(ind,16,cmd,0);
  char*map=glMapNamedBufferRange(ubo,0,65536,0x2|0x40|0x20|0x10);
  U ub=pr(sh(0x8B31,fs),sh(0x8B30,"#version 460\nlayout(std140,binding=0)uniform B{vec4 c;};out vec4 o;void main(){o=c;}"));
  glFinish();while(glGetError());
  int(*begin)(void)=g("glt_begin"),(*end)(void)=g("glt_end");void(*report)(const char*)=g("glt_report");if(mode)printf("begin %d\n",begin());
  
  GLint on;CGLIsEnabled(x,kCGLCEMPEngine,&on);printf("mode %d engine=%d %s\n",mode,on,ver);
  #define SOL(f,r,g_,b){glBindFramebuffer(0x8D40,fb[f]);glViewport(0,0,64,64);glUseProgram(solid);glUniform4f(0,(r)/255.f,(g_)/255.f,(b)/255.f,1);glDrawArrays(4,0,3);}
  for(int it=0;it<3;it++){int R=40+it*30;
    SOL(0,R,200,10) check("solid draw",fb[0],R,200,10);
    SOL(0,R,100,10) glBindFramebuffer(0x8D40,fb[1]);glUseProgram(copy);glBindTextureUnit(0,tex[0]);glDrawArrays(4,0,3);check("render then sample",fb[1],R,100,10);
    SOL(0,R,90,20) glUseProgram(cimg);glBindTextureUnit(0,tex[0]);glBindImageTexture(0,tex[1],0,0,0,0x88B9,0x8058);glDispatchCompute(8,8,1);glMemoryBarrier(~0u);check("draw->compute image",fb[1],20,90,R);
    glBindFramebuffer(0x8D40,fb[2]);glUseProgram(copy);glBindTextureUnit(0,tex[1]);glDrawArrays(4,0,3);check("compute image->draw",fb[2],20,90,R);
    glUseProgram(cbuf);glUniform4f(0,R/255.f,.2f,.4f,1);glBindBufferBase(0x90D2,1,ss);glDispatchCompute(1,1,1);glMemoryBarrier(~0u);glBindFramebuffer(0x8D40,fb[3]);glUseProgram(ssv);glDrawArrays(4,0,3);check("compute ssbo->vertex",fb[3],R,51,102);
    F w[4]={.2f,R/255.f,.6f,1};glNamedBufferSubData(ss,0,16,w);glBindFramebuffer(0x8D40,fb[3]);glUseProgram(ssv);glBindBufferBase(0x90D2,1,ss);glDrawArrays(4,0,3);check("subdata ssbo->vertex",fb[3],51,R,153);
    F u[4]={R/255.f,.8f,.2f,1};memcpy(map,u,16);glFlushMappedNamedBufferRange(ubo,0,16);glBindFramebuffer(0x8D40,fb[3]);glUseProgram(ub);glBindBufferBase(0x8A11,0,ubo);glDrawArrays(4,0,3);check("mapped ubo",fb[3],R,204,51);
    unsigned char q[4]={R,7,77,255};glClearTexImage(tex[2],0,0x1908,0x1401,q);check("clear tex image",fb[2],R,7,77);
    SOL(0,R,33,44) glCopyImageSubData(tex[0],0x0DE1,0,0,0,0,tex[3],0x0DE1,0,0,0,0,64,64,1);check("copy image",fb[3],R,33,44);
    glBindFramebuffer(0x8D40,fb[2]);glUseProgram(solid);glUniform4f(0,.4f,.2f,R/255.f,1);glBindBuffer(0x8F3F,ind);glMultiDrawArraysIndirect(4,0,1,0);check("indirect draw",fb[2],102,51,R);
    SOL(0,R,55,66) glBlitNamedFramebuffer(fb[0],fb[1],0,0,64,64,0,0,64,64,0x4000,0x2600);check("named blit",fb[1],R,55,66);
  }
  for(int it=0;it<20;it++){int R=10+it*12;
    {unsigned char*px=malloc(80*70*4);memset(px,0,80*70*4);for(int y=0;y<64;y++)for(int q=0;q<64;q++){unsigned char*t=px+((y+3)*80+q+5)*4;t[0]=R;t[1]=q*2;t[2]=y*2;t[3]=255;}
     glPixelStorei(0x0CF2,80);glPixelStorei(0x0CF3,3);glPixelStorei(0x0CF4,5);if(it&1)glTextureSubImage2D(tex[2],0,0,0,64,64,0x1908,0x1401,px);else{glBindTexture(0x0DE1,tex[2]);glTexSubImage2D(0x0DE1,0,0,0,64,64,0x1908,0x1401,px);}memset(px,99,80*70*4);free(px);glPixelStorei(0x0CF2,0);glPixelStorei(0x0CF3,0);glPixelStorei(0x0CF4,0);check("client texture upload",fb[2],R,64,64);}
    {F v[4]={R/255.f,.4f,.6f,1};I first[2]={0,0},cnt[2]={0,3};glBindFramebuffer(0x8D40,fb[3]);glUseProgram(solid);glUniform4fv(0,1,v);v[0]=9;glMultiDrawArrays(4,first,cnt,2);cnt[1]=0;check("uniform array + multidraw",fb[3],R,102,153);}
    {F c4[4]={.2f,.4f,R/255.f,1};glClearNamedFramebufferfv(fb[1],0x1800,0,c4);c4[0]=1;check("clear named fb",fb[1],51,102,R);}
    {void*s=glFenceSync(0x9117,0);U r=glClientWaitSync(s,1,1000000000ul);if(r!=0x911A&&r!=0x911C){fails++;printf("   FAIL fence %x\n",r);}glDeleteSync(s);s=glFenceSync(0x9117,0);glFlush();int n=0;while(glClientWaitSync(s,1,0)==0x911B&&++n<20000000);if(n>=20000000){fails++;puts("   FAIL fence poll");}glDeleteSync(s);if(glGetUniformLocation(solid,"col")!=0||glGetUniformLocation(solid,"nope")!=-1){fails++;puts("   FAIL location");}}
  }
  {void(*verify)(int)=g("glt_verify");verify(1);srand(7);I o[4];unsigned char b[4];
   U pn[]={0x8B8D,0x85B5,0x8CA6,0x8CAA,0x84E0,0x8069,0x8919,0x8894,0x8A28,0x90D3,0x88EF,0x0BA2,0x0C10,0x80C9,0x80CB,0x0CF5,0x0CF2,0x8872,0x0B72,0x8F43};
   U cp[]={0x0BE2,0x0B71,0x0B44,0x0C11,0x0B90};U tx[8];glGenTextures(8,tx);for(int i=0;i<8;i++)glBindTexture(0x0DE1,tx[i]);
   for(int n=0;n<40000;n++){int r=rand();F fv[16]={0};P lv;switch(r%34){case 22:glUseProgram(solid);glUniform4f(0,(r>>8&255)/255.f,.5f,.25f,1);break;case 23:fv[0]=(r>>8&255);fv[3]=7;glProgramUniform4fv(solid,0,1,fv);break;case 24:case 25:glGetUniformfv(solid,0,fv);break;case 26:glViewportIndexedf(r>>8&3,1,2,r>>10&63,5);break;case 27:glGetFloati_v(0x0BA2,r>>8&3,fv);break;
    case 28:glBindBufferRange(0x8A11,r>>8&7,ubo,(r>>12&15)*256,256);break;case 29:glGetInteger64i_v(r&64?0x8A29:0x8A2A,r>>8&7,&lv);break;case 30:if(!(r&0xF00))glNamedFramebufferTexture(fb[r>>12&3],0x8CE0,r&64?0:tex[r>>12&3],0);break;case 31:glCheckFramebufferStatus(r&64?0x8CA8:0x8CA9);break;case 32:glGetNamedFramebufferAttachmentParameteriv(fb[r>>8&3],0x8CE0,r&64?0x8CD0:0x8CD1,o);break;case 33:glGetIntegeri_v(0x8919,r>>8&15,o);break;
    case 0:glUseProgram(r&64?solid:copy);break;case 1:glActiveTexture(0x84C0+(r>>8)%16);break;case 2:glBindTexture(0x0DE1,tx[(r>>8)&7]);break;
    case 3:glBindTextureUnit((r>>8)%16,r&64?tx[(r>>12)&7]:0);break;case 4:glBindFramebuffer(r&64?0x8D40:r&128?0x8CA8:0x8CA9,fb[(r>>9)&3]);break;case 5:glBindBufferBase(r&64?0x90D2:0x8A11,(r>>8)&7,r&128?ss:ubo);break;
    case 6:glBindBuffer(0x8892,r&64?ss:0);break;case 7:(r&64?glEnable:glDisable)(cp[(r>>8)%5]);break;case 8:glBlendFuncSeparate(1,0x303,r&64?1:0,0x303);break;case 9:glDepthMask(r&64?1:0);break;
    case 10:glViewport(0,0,(r>>8)&63,64);break;case 11:glScissor(1,2,(r>>8)&63,9);break;case 12:glPixelStorei(0x0CF5,1<<((r>>8)&3));break;case 13:glColorMaski((r>>8)&3,r&64?1:0,1,1,r&128?1:0);break;
    case 14:glBindImageTexture((r>>8)&7,tex[(r>>12)&3],0,0,0,0x88B9,0x8058);break;case 15:if(!(r&0xF00)){int k=(r>>12)&7;glDeleteTextures(1,&tx[k]);glGenTextures(1,&tx[k]);glBindTexture(0x0DE1,tx[k]);}break;case 16:glBindBuffer(0x8F3F,r&64?ind:0);break;
    case 17:glIsEnabled(cp[(r>>8)%5]);break;case 18:glGetIntegeri_v(r&64?0x90D3:0x8A28,(r>>8)&7,o);break;case 19:glGetIntegeri_v(0x8F3A+((r>>12)%5==2?0:(r>>12)%5),(r>>8)&7,o);break;case 20:glGetBooleani_v(0x0C23,(r>>8)&3,b);break;default:glGetIntegerv(pn[(r>>8)%20],o);}}
   for(int i=0;i<4;i++)glNamedFramebufferTexture(fb[i],0x8CE0,tex[i],0);
   verify(0);
   {U q;glGenQueries(1,&q);for(int n=0;n<200;n++){glBindFramebuffer(0x8D40,fb[0]);glUseProgram(solid);glViewport(0,0,64,64);glDisable(0x0B71);glDisable(0x0C11);glDisable(0x0B44);glDisable(0x0B90);glBeginQuery(0x8914,q);if(n&1)glDrawArrays(4,0,3);glEndQuery(0x8914);glFlush();I ok=0;while(!ok)glGetQueryObjectiv(q,0x8867,&ok);unsigned long v=99;glGetQueryObjectui64v(q,0x8866,&v);if((v>0)!=(n&1)){fails++;printf("   FAIL query %d said %lu\n",n,v);break;}}}
   {/* persistent report */U rb;glCreateBuffers(1,&rb);glNamedBufferStorage(rb,64,0,0x1|0x40|0x80|0x100);F*m=glMapNamedBufferRange(rb,0,64,0x1|0x40|0x80);int bad=0;for(int n=0;n<200;n++){glUseProgram(cbuf);glUniform4f(0,n,1,2,3);glBindBufferBase(0x90D2,1,rb);glDispatchCompute(1,1,1);glMemoryBarrier(~0u);void*s=glFenceSync(0x9117,0);glFlush();while(glClientWaitSync(s,1,0)==0x911B);glDeleteSync(s);if(m[0]!=n||m[3]!=3)bad++;}if(bad){fails++;printf("   FAIL persistent report %d of 200 (last %g)\n",bad,m[0]);}}
   {CGLError e=CGLCreateContext(pf,x,&other);pthread_t t;pthread_create(&t,0,relay,0);int got=0,spin=0;for(int n=0;n<3000;n++){glBindFramebuffer(0x8D40,fb[0]);glUseProgram(solid);glUniform4f(0,1,1,1,1);glDrawArrays(4,0,3);void*s=glFenceSync(0x9117,0);glFlush();spin=0;while(toOther&&++spin<2000000)usleep(2);toOther=s;void*b=toMain;if(b){int k=0;while(glClientWaitSync(b,0,0)==0x911B&&++k<200000)usleep(5);if(k>=200000){fails++;puts("   FAIL relayed fence never signaled");break;}glDeleteSync(b);toMain=0;got++;}if(n==1000||n==2000){end();begin();}}relayDone=1;pthread_join(t,0);if(e||got<2000){fails++;printf("   FAIL relay err %d got %d of %d\n",e,got,relayed);}while(glGetError());}
   if(mode){/* the presenter asks about a fence that the worker has yet to make: it must hear "not yet" at once */pthread_t t;int late=0;for(int n=0;n<20;n++){glFinish();glBindFramebuffer(0x8D40,fb[0]);glUseProgram(solid);for(int d=0;d<20000;d++){glUniform4f(0,d&1,1,1,1);glDrawArrays(4,0,3);}polled=glFenceSync(0x9117,0);glFlush();pthread_create(&t,0,poll,0);pthread_join(t,0);if(firstPoll!=0x911B||pollTook>pollDone/2)late++;glDeleteSync(polled);}printf("   first poll took %.2f ms of %.2f ms\n",pollTook,pollDone);if(late>4){fails++;printf("   FAIL %d of 20 polls waited for the worker\n",late);}}
   for(int i=0;i<500;i++){void*s=glFenceSync(0x9117,0);if(i%7==0)usleep(300);glClientWaitSync(s,1,~0ul>>1);glDeleteSync(s);}
   for(int i=0;i<16;i++){glBindTextureUnit(i,0);glColorMaski(i&7,1,1,1,1);}for(int i=0;i<5;i++)glDisable(cp[i]);glPixelStorei(0x0CF5,4);glUseProgram(solid);while(glGetError());}
  for(int f=0;f<30;f++){glFinish();double t=cpu();for(int p=0;p<20;p++){SOL(p&1,p,9,9);for(int d=0;d<100;d++){glUniform4f(0,d/255.f,p/255.f,0,1);glDrawArrays(4,0,3);}}glFlush();if(f==29)printf("   caller CPU for 2000 draws: %.2f ms\n",cpu()-t);}
  if(mode){report("/dev/stdout");printf("end %d ctx %d begin %d\n",end(),CGLGetCurrentContext()==x,begin());}
  check("after load",fb[1],99,19,0);printf("   %d failures\n",fails);return fails!=0;}
