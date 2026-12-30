package com.qidate.qisplan2.ghost.module;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModuleDomain.PaperTone;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainDepthTarget;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModuleDomain;
import net.neoforged.neoforge.client.ClientHooks;
import net.minecraft.ResourceLocationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import com.qidate.qisplan2.ghost.domain.client.renderer.DomainShaderLayout;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import com.qidate.qisplan2.ghost.module.domain.DomainTint;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModuleDomain.DomainMist;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModuleDomain.GhostDomainFlames;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostTextureUpload;
import org.lwjgl.BufferUtils;
import java.nio.file.Files;
import java.nio.file.Path;

/** 使用隐藏 OpenGL 上下文编译并链接真实资源；不启动游戏或显示窗口。 */
public final class DomainShaderTest {
    private DomainShaderTest() {}
    /** 与实际绘制使用相同的参数布局、降级和组合逻辑。 */
    private static DomainShaderLayout layout(boolean lite){
        var effects=List.<GhostDomainVisualEffect>of(new PaperTone(),new DomainTint(.5F,0,1,0),
                new DomainMist(.1F,0,2,false),new GhostDomainFlames(1,.22F,1));
        return new DomainShaderLayout(lite?effects.stream().map(GhostDomainVisualEffect::lightweight).toList():effects);
    }

    private static String source(Path core,String name) throws IOException {
        String template=Files.readString(core.resolve(name+".fsh"));
        if(!name.startsWith("domain_atmosphere"))return template;
        var layout=layout(name.endsWith("_lite"));
        String pipeline=Files.readString(core.resolve("../include/domain_pipeline.glsl"));
        for(var parts:layout.variants().values()){
            String variant=layout.compose(template,pipeline,parts);
            GL20.glDeleteShader(compile(GL20.GL_FRAGMENT_SHADER,preprocess(core,variant),parts.toString()));
        }
        String combined=layout.compose(template,pipeline,layout.fragments());
        if(name.endsWith("_lite") && (combined.contains("fire.glsl") || combined.contains("modules/ghost_mist/mist.glsl")))
            throw new AssertionError("Heavy fragments present in lightweight shader");
        return combined;
    }

    /** 测例只指定颜色、强度与可见度，实际 GPU 列号由声明派生。 */
    private static float[] pack(float[] input,boolean lite){
        var layout=layout(lite);
        float[] output=new float[input.length/12*4*layout.width()];
        for(int i=0;i<input.length;i+=12){
            int row=i/12*4*layout.width();
            System.arraycopy(input,i,output,row,4);
            output[row+4]=1-input[i+11];
            layout.merge(output,row,new DomainTint(input[i+4],0,1,0),1,1);
            layout.merge(output,row,new DomainMist(input[i+5],input[i+6],input[i+7],lite),1,1);
            if(input[i+8]>0){
                var fire=new GhostDomainFlames(input[i+8],input[i+9],input[i+10]);
                layout.merge(output,row,lite?fire.lightweight():fire,1,1);
            }
        }
        return output;
    }

    public static void main(String[] args) throws Exception {
        if(!GLFW.glfwInit())throw new IllegalStateException("GLFW unavailable");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE,GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window=GLFW.glfwCreateWindow(16,16,"Domain shader validation",0,0);
        if(window==0)throw new IllegalStateException("OpenGL context unavailable");
        try {
            GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();
            RenderSystem.initRenderThread();
            verifyWorldDepth();
            verifyMistDensity();
            Path core=Path.of(args[0]);
            // 旧写法必须失败，保证测试不会再次绕开资源命名空间错误。
            boolean rejected=false;
            try { preprocess(core,"#version 150\n#moj_import \"domain_conflict.glsl\"\n"); }
            catch(UncheckedIOException expected) { rejected=true; }
            if(!rejected)throw new AssertionError("Missing namespace must not resolve to mod resources");
            boolean duplicateRejected=false;
            try { preprocess(core,"#version 150\n#moj_import \"qisplan2:isolation_visibility.glsl\"\n",true); }
            catch(ResourceLocationException expected) { duplicateRejected=true; }
            if(!duplicateRejected)throw new AssertionError("Legacy relative import must reproduce duplicate namespace failure");
            for(String name:new String[]{"domain_atmosphere","domain_atmosphere_lite","modules/ghost_painting/core","modules/ghost_painting/transition","painting_title","ghost_isolation_region","ghost_isolation_stencil"}) {
                String vertexName=switch(name) {
                    case "ghost_isolation_region" -> "ghost_isolation_stencil";
                    case "domain_atmosphere_lite","modules/ghost_painting/core","modules/ghost_painting/transition" -> "domain_atmosphere";
                    default -> name;
                };
                int vertex=compile(GL20.GL_VERTEX_SHADER,Files.readString(core.resolve(vertexName+".vsh")),name);
                String fragmentSource=source(core,name);
                String normal=preprocess(core,fragmentSource);
                // 兼容层会给相对导入补上当前命名空间；绝对导入不应被再次改写。
                String compatible=preprocess(core,fragmentSource,true);
                if(!normal.equals(compatible))throw new AssertionError(name+": namespace completion changed shader source");
                int fragment=compile(GL20.GL_FRAGMENT_SHADER,compatible,name);
                int program=GL20.glCreateProgram();GL20.glAttachShader(program,vertex);GL20.glAttachShader(program,fragment);
                GL20.glLinkProgram(program);
                if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0)throw new AssertionError(name+": "+GL20.glGetProgramInfoLog(program));
                GL20.glDeleteProgram(program);GL20.glDeleteShader(vertex);GL20.glDeleteShader(fragment);
                System.out.println(name+" GLSL compile and link passed");
            }
            verifyAtmosphere(core,"domain_atmosphere");
            verifyAtmosphere(core,"domain_atmosphere_lite");
            verifyIsolationVisibility(core);
            verifyTextureUpload();
            verifyFlamePixels(core);
            verifyPaintingTransition(core);
        } finally {GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
    }
    /** 复现极佳画质最后一次 blit 清空主深度，切换回普通画质后不能沿用旧纹理。 */
    private static void verifyWorldDepth() {
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        var main = new TextureTarget(1, 1, true, false);
        var translucent = new TextureTarget(1, 1, true, false);
        try {
            main.bindWrite(true);
            GL11.glClearDepth(.25);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            translucent.copyDepthFrom(main);
            main.bindWrite(true);
            GL11.glClearDepth(1);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            GhostDomainDepthTarget.prepare(main, translucent);
            if (GhostDomainDepthTarget.textureId() != translucent.getDepthTextureId())
                throw new AssertionError("Fabulous world depth lost");
            checkDepth(.25F);
            GhostDomainDepthTarget.prepare(main, null);
            if (GhostDomainDepthTarget.textureId() == main.getDepthTextureId())
                throw new AssertionError("Reading current draw attachment");
            checkDepth(1);
            GhostDomainDepthTarget.destroy();
            if (!GL11.glIsTexture(translucent.getDepthTextureId()))
                throw new AssertionError("Vanilla texture was deleted");
            System.out.println("Fabulous and ordinary world depth selection passed");
        } finally {
            GL11.glClearDepth(1);
            GhostDomainDepthTarget.destroy();
            translucent.destroyBuffers();
            main.destroyBuffers();
            if (!depthTest) RenderSystem.disableDepthTest();
        }
    }

    private static void checkDepth(float expected) {
        var depth = BufferUtils.createFloatBuffer(1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, GhostDomainDepthTarget.textureId());
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        if (Math.abs(depth.get(0) - expected) > .0001F)
            throw new AssertionError("Wrong scene depth " + depth.get(0));
    }

    private static void verifyMistDensity() {
        var mist = GhostMistModuleDomain.DEFINITION.effects().stream()
                .filter(DomainMist.class::isInstance).map(DomainMist.class::cast).findFirst().orElseThrow();
        for (var effect : List.of(mist, mist.lightweight())) {
            for (double strength : new double[]{5, 800, 1968300}) {
                float[] row = new float[4];
                effect.merge(row, 0, 1, strength);
                if (Math.abs(row[0] - .045F * 5) > .00001F)
                    throw new AssertionError("Mist density changed with combat strength");
            }
        }
    }

    /** 在真实 GPU 上验证大气混合、隔绝、嵌套扣除、同级权重及超过一批的空间。 */
    private static void verifyAtmosphere(Path core,String shader) throws Exception {
        String vertexSource="""
                #version 150
                out vec2 texCoord;
                void main() {
                    vec2 p=vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                    gl_Position=vec4(p*2.0-1.0,0.0,1.0); texCoord=p;
                }
                """;
        int vertex=compile(GL20.GL_VERTEX_SHADER,vertexSource,"atmosphere pixel vertex");
        int fragment=compile(GL20.GL_FRAGMENT_SHADER,preprocess(core,source(core,shader)),"atmosphere pixel fragment");
        int program=GL20.glCreateProgram(), vao=GL30.glGenVertexArrays();
        int[] textures=new int[6];
        String[] samplers={"DiffuseSampler","MainDepthSampler","RegionIdentity","AtmosphereData","DomainConflictGeometry","DomainConflictCuts"};
        try {
            GL20.glAttachShader(program,vertex);GL20.glAttachShader(program,fragment);GL20.glLinkProgram(program);
            if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0)throw new AssertionError(GL20.glGetProgramInfoLog(program));
            GL20.glUseProgram(program); GL30.glBindVertexArray(vao); GL11.glViewport(0,0,1,1);
            float[] identity={1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program,"InverseProjection"),false,identity);
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program,"InverseView"),false,identity);
            for(int i=0;i<textures.length;i++) {
                textures[i]=GL11.glGenTextures(); GL20.glUniform1i(GL20.glGetUniformLocation(program,samplers[i]),i);
            }
            for(int test=0;test<23;test++) {
                int count=test==20?2:test==16?2:test>=10?1:test>=8?2:test>=6?33:test>=3?2:1;
                float[] geometry=new float[count*8], optical=new float[count*12], cuts=new float[count*count*4];
                for(int i=0;i<count;i++) {
                    geometry[i*8+3]=4; geometry[i*8+4]=100; geometry[i*8+5]=0;
                    geometry[i*8+6]=1; geometry[i*8+7]=i;
                    optical[i*12]=1; optical[i*12+4]=.5F;
                    for(int j=0;j<count;j++)cuts[(i*count+j)*4+1]=1;
                }
                // 可见长度 2，半径 4，染色系数 .5，故单域红色贡献 .2。
                float expectedRed=.2F, expectedGreen=0;
                // 视线穿过同样两格雾，分别验证源头、半径中点及边缘的消光。
                if(test==1||test>=10 && test<=16){
                    geometry[0]=test==1?0:test==10?2:3;
                    optical[0]=.78F;optical[4]=0;optical[5]=.1F;optical[7]=2;
                    expectedRed=test==1?.325F:test==10?.047F:.003F;
                    // 即使光程与浓度乘积很大，边缘仍然允许看见远景。
                    if(test==12){geometry[0]=3.8F;optical[5]=20;expectedRed=.008F;}
                }
                // 相机在域外。分别穿过核心、擦过外沿、只看到前景遮挡前的一小段雾。
                if(test>=13 && test<=16){
                    geometry[0]=test==14?.48F:0;
                    geometry[2]=test==15?1.45F:.75F;
                    geometry[3]=.5F;
                    optical[5]=1;
                    // 光程被截为 .75，沿途密度数值积分得到红色约 .477。
                    expectedRed=test==13?.477F:0;
                    // 内层鬼域挖掉核心后，外域只剩薄雾，不能借用被挖去的核心浓度。
                    if(test==16){
                        geometry[10]=.75F;
                        geometry[11]=.45F;
                        optical[16]=0;
                        cuts[4]=1;
                    }
                }
                // 同一空间染色与雾的透射率相乘。轻量火幕独立退化成最低染色。
                if(test==17){optical[5]=.1F;optical[7]=2;expectedRed=.2F+.8F*.325F/.78F;}
                if(test==18){
                    optical[4]=0;
                    if(shader.endsWith("_lite")){
                        optical[8]=1;optical[9]=.22F;optical[10]=1;
                        expectedRed=.18F;
                    }else expectedRed=0;
                }
                if(test==2) { optical[3]=1/256F;expectedRed=0; }
                if(test==3) { optical[12]=0;optical[13]=1;cuts[4]=1;expectedRed=0;expectedGreen=.2F; }
                if(test==4) { optical[12]=0;optical[13]=1;expectedRed=.09F;expectedGreen=.1F; }
                if(test==5) { geometry[15]=0;optical[12]=0;optical[13]=1;expectedRed=.16F;expectedGreen=.2F; }
                // 红域淡化一半或完全隐藏时，重叠绿域的贡献始终保持原值。
                if(test==8||test==9){
                    optical[11]=test==8?.5F:1F;optical[12]=0;optical[13]=1;
                    expectedRed=test==8?.045F:0;expectedGreen=.1F;
                }
                if(test==6||test==7) {
                    for(int i=0;i<count;i++) { geometry[i*8]=100; optical[i*12+4]=0; }
                    int index=test==6?0:32;geometry[index*8]=0; optical[index*12+4]=.5F;
                    expectedRed=.2F;
                }
                if(test==20){
                    // 同心域沿视线各占一格。弱域核心半径 .5，强域在两侧。
                    geometry[13]=.125F;
                    optical[12]=0; optical[13]=1;
                    cuts[4]=cuts[6]=cuts[8]=cuts[11]=1;
                    cuts[5]=cuts[9]=0;
                    expectedRed=.09F; expectedGreen=.1F;
                }
                float[][] values={{0,0,0,1},{1,0,0,1},{0,0,0,1},pack(optical,shader.endsWith("_lite")),geometry,cuts};
                // 近裁面 z=-1，深度 .25 的墙位于 z=-.5。仅墙前半格有光程。
                if(test==21 || test==22) {
                    values[1][0]=.25F;
                    expectedRed=.05F;
                    if(test==22) {
                        // 将整个染色、雾和火幕放到墙后，应完全保留场景底色。
                        geometry[3]=.4F;
                        optical[5]=1; optical[8]=1; optical[9]=.22F; optical[10]=1;
                        values[3]=pack(optical,shader.endsWith("_lite"));
                        values[0][0]=.24F;values[0][1]=.53F;
                        expectedRed=.24F; expectedGreen=.53F;
                    }
                }
                if(test==19)layout(shader.endsWith("_lite")).merge(values[3],0,new PaperTone(),1,1);
                int[] widths={1,1,1,layout(shader.endsWith("_lite")).width(),2,count}, heights={1,1,1,count,count,count};
                for(int i=0;i<textures.length;i++) {
                    GL13.glActiveTexture(GL13.GL_TEXTURE0+i);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D,textures[i]);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
                    var buffer=BufferUtils.createFloatBuffer(values[i].length);buffer.put(values[i]).flip();
                    GhostTextureUpload.rgba32f(widths[i],heights[i],buffer,true);
                }
                GL20.glUniform1i(GL20.glGetUniformLocation(program,"DomainConflictCount"),count);
                GL20.glUniform1i(GL20.glGetUniformLocation(program,"BatchOffset"),test==7?32:0);
                GL20.glUniform1i(GL20.glGetUniformLocation(program,"BatchCount"),test==7?1:Math.min(32,count));
                GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
                var pixel=BufferUtils.createByteBuffer(4);GL11.glReadPixels(0,0,1,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixel);
                float red=Byte.toUnsignedInt(pixel.get(0))/255F,green=Byte.toUnsignedInt(pixel.get(1))/255F;
                if(test==19){
                    float blue=Byte.toUnsignedInt(pixel.get(2))/255F;
                    if(green<.025F || Math.abs(red-green)>.025F || Math.abs(red-blue)>.045F)
                        throw new AssertionError("Painting pixel: "+red+","+green+","+blue);
                    continue;
                }
                if(Math.abs(red-expectedRed)>.012 || Math.abs(green-expectedGreen)>.012)
                    throw new AssertionError("Atmosphere pixel case "+test+": "+red+","+green+" expected "+expectedRed+","+expectedGreen);
            }
            System.out.println("Atmosphere GPU pixels passed: wall occlusion, paper tone, tint, fog, isolation, nesting, equal-grade overlap, same source and 33-domain batches");
        } finally {
            GL20.glUseProgram(0);GL30.glBindVertexArray(0);GL30.glDeleteVertexArrays(vao);
            for(int texture:textures)GL11.glDeleteTextures(texture);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL20.glDeleteProgram(program);GL20.glDeleteShader(vertex);GL20.glDeleteShader(fragment);
        }
    }
    /** 实际绘制过场，确认加载时完全遮住两端画面，普通画复色、核心保留灰度。 */
    private static void verifyPaintingTransition(Path core) throws Exception {
        int width=960,height=540;
        String vertexSource="#version 150\nout vec2 texCoord;void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);texCoord=p;gl_Position=vec4(p*2.0-1.0,0.0,1.0);}";
        int vertex=compile(GL20.GL_VERTEX_SHADER,vertexSource,"painting transition vertex");
        int fragment=compile(GL20.GL_FRAGMENT_SHADER,preprocess(core,source(core,"modules/ghost_painting/transition")),"painting transition fragment");
        int program=GL20.glCreateProgram(),vao=GL30.glGenVertexArrays(),fbo=GL30.glGenFramebuffers(),output=GL11.glGenTextures();
        int input=GL11.glGenTextures(),origin=GL11.glGenTextures();
        try {
            GL20.glAttachShader(program,vertex);GL20.glAttachShader(program,fragment);GL20.glLinkProgram(program);
            if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0)throw new AssertionError(GL20.glGetProgramInfoLog(program));
            GL20.glUseProgram(program);GL30.glBindVertexArray(vao);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,output);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,width,height,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,(java.nio.ByteBuffer)null);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,fbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,output,0);
            if(GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)!=GL30.GL_FRAMEBUFFER_COMPLETE)throw new AssertionError("Transition test FBO");
            GL11.glViewport(0,0,width,height);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,origin);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
            var view=BufferUtils.createFloatBuffer(8);
            view.put(new float[]{.1f,.1f,.2f,1,.8f,.9f,.7f,1}).flip();
            GhostTextureUpload.rgba32f(2,1,view,true);
            GL20.glUniform1i(GL20.glGetUniformLocation(program,"OriginSampler"),1);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,input);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
            GL20.glUniform1i(GL20.glGetUniformLocation(program,"DiffuseSampler"),0);
            var pixels=BufferUtils.createByteBuffer(width*height*4);
            byte[] loading=new byte[width*height];
            // 最深墨色在切换采样源的前后必须逐像素相同。最后检查入画中段仍保留景物。
            float[] ink={1,1,0,0,.48f,.76f,.52f};
            for(int step=0;step<ink.length;step++){
                var color=BufferUtils.createFloatBuffer(4);
                color.put(new float[]{step==1?0:.8f,.3f,.1f,1}).flip();
                GhostTextureUpload.rgba32f(1,1,color,true);
                GL20.glUniform4f(GL20.glGetUniformLocation(program,"Travel"),ink[step],2f,(float)width/height,1);
                boolean departing=step==0 || step==6;
                GL20.glUniform3f(GL20.glGetUniformLocation(program,"Style"),departing?0:1,step==3?1:0,step>=3?1:0);
                GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
                GL11.glReadPixels(0,0,width,height,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
                int min=255,max=0;
                for(int y=0;y<height;y++)for(int x=0;x<width;x++){
                    int p=(y*width+x)*4;
                    int r=pixels.get(p)&255,g=pixels.get(p+1)&255,b=pixels.get(p+2)&255;
                    min=Math.min(min,r);max=Math.max(max,r);
                    if(step==2){
                        if(Math.abs(r-204)>1 || Math.abs(g-77)>1 || Math.abs(b-26)>1)throw new AssertionError("Colour did not return");
                    }else if(r!=g || g!=b)throw new AssertionError("Expected ink wash at "+step);
                    if(step==0)loading[p/4]=(byte)r;
                    if(step==6 && ((x<width/4 && r>110) || (x>3*width/4 && r<165)))
                        throw new AssertionError("Departure view lost before ink wash");
                    if(step==1 && (loading[p/4]&255)!=r)throw new AssertionError("Loading frame leaked");
                }
                if(step==0 && max-min<120)throw new AssertionError("Missing ink contrast");
                if(step==5 && (max-min<35 || max-min>=245))throw new AssertionError("Missing ink diffusion");
            }
            System.out.println("Painting GPU pixels passed: loading cover, ink wash, core and colour reveal");
        }finally{
            GL20.glUseProgram(0);GL30.glBindVertexArray(0);GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,0);
            GL11.glDeleteTextures(origin);GL11.glDeleteTextures(input);GL11.glDeleteTextures(output);
            GL30.glDeleteFramebuffers(fbo);GL30.glDeleteVertexArrays(vao);
            GL20.glDeleteProgram(program);GL20.glDeleteShader(vertex);GL20.glDeleteShader(fragment);
        }
    }

    /** 在隐藏帧缓冲中验证火幕实际像素、混色与嵌套裁剪，并导出便于目视检查的预览。 */
    private static void verifyFlamePixels(Path core) throws Exception {
        int width=384,height=216;
        String vertexSource="#version 150\nout vec2 texCoord;void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);texCoord=p;gl_Position=vec4(p*2.0-1.0,0.0,1.0);}";
        int vertex=compile(GL20.GL_VERTEX_SHADER,vertexSource,"flame pixel vertex");
        int fragment=compile(GL20.GL_FRAGMENT_SHADER,preprocess(core,source(core,"domain_atmosphere")),"flame pixel fragment");
        int program=GL20.glCreateProgram(),vao=GL30.glGenVertexArrays(),fbo=GL30.glGenFramebuffers(),output=GL11.glGenTextures();
        int[] textures=new int[6];
        String[] samplers={"DiffuseSampler","MainDepthSampler","RegionIdentity","AtmosphereData","DomainConflictGeometry","DomainConflictCuts"};
        try {
            GL20.glAttachShader(program,vertex);GL20.glAttachShader(program,fragment);GL20.glLinkProgram(program);
            if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0)throw new AssertionError(GL20.glGetProgramInfoLog(program));
            GL20.glUseProgram(program);GL30.glBindVertexArray(vao);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,output);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,width,height,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,(java.nio.ByteBuffer)null);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,fbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,output,0);
            if(GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)!=GL30.GL_FRAMEBUFFER_COMPLETE)throw new AssertionError("Flame test FBO");
            GL11.glViewport(0,0,width,height);
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program,"InverseProjection"),false,
                    new org.joml.Matrix4f().perspective((float)Math.toRadians(75),(float)width/height,.1F,128).invert().get(new float[16]));
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program,"InverseView"),false,new org.joml.Matrix4f().get(new float[16]));
            GL20.glUniform3f(GL20.glGetUniformLocation(program,"CameraPos"),0,2,0);
            GL20.glUniform1f(GL20.glGetUniformLocation(program,"Time"),3);
            GL20.glUniform1i(GL20.glGetUniformLocation(program,"BatchOffset"),0);
            GL20.glUniform1i(GL20.glGetUniformLocation(program,"BatchCount"),1);
            for(int i=0;i<6;i++){textures[i]=GL11.glGenTextures();GL20.glUniform1i(GL20.glGetUniformLocation(program,samplers[i]),i);}
            for(int scenario=0;scenario<4;scenario++) {
                int count=scenario==3?2:1;
                float[] optical={.25F,1,.65F,0,0,0,0,8,scenario==2?0:1,.22F,1,0};
                if(scenario==1){optical[0]=1;optical[1]=.7F;optical[2]=0;}
                float[] geometry=count==1?new float[]{0,0,0,48,30,3,1,0}:new float[]{0,0,0,48,30,3,1,0,0,0,0,48,30,4,1,1};
                float[] cuts=count==1?new float[]{0,1,0,0}:new float[]{0,1,0,0,1,1,0,0,0,1,0,0,0,1,0,0};
                float[][] values={{.04F,.05F,.07F,1},{1,0,0,1},{0,0,0,1},pack(optical,false),geometry,cuts};
                int[] widths={1,1,1,layout(false).width(),2,count},heights={1,1,1,1,count,count};
                for(int i=0;i<6;i++) {
                    GL13.glActiveTexture(GL13.GL_TEXTURE0+i);GL11.glBindTexture(GL11.GL_TEXTURE_2D,textures[i]);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
                    var data=BufferUtils.createFloatBuffer(values[i].length);data.put(values[i]).flip();
                    GhostTextureUpload.rgba32f(widths[i],heights[i],data,true);
                }
                GL20.glUniform1i(GL20.glGetUniformLocation(program,"DomainConflictCount"),count);
                GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
                var pixels=BufferUtils.createByteBuffer(width*height*4);GL11.glReadPixels(0,0,width,height,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
                var image=new java.awt.image.BufferedImage(width,height,java.awt.image.BufferedImage.TYPE_INT_RGB);
                int bright=0;long red=0,green=0;
                for(int y=0;y<height;y++)for(int x=0;x<width;x++) {
                    int offset=(y*width+x)*4,rv=Byte.toUnsignedInt(pixels.get(offset)),gv=Byte.toUnsignedInt(pixels.get(offset+1)),bv=Byte.toUnsignedInt(pixels.get(offset+2));
                    if(Math.max(rv,gv)>50)bright++;red+=rv;green+=gv;
                    image.setRGB(x,height-1-y,(rv<<16)|(gv<<8)|bv);
                }
                if(scenario<2 && bright<100)throw new AssertionError("Fire must produce visible luminous tongues: "+bright);
                if(scenario==0 && green<=red)throw new AssertionError("Cyan flame color lost");
                if(scenario==1 && red<=green)throw new AssertionError("Golden flame color lost");
                if(scenario>=2 && bright!=0)throw new AssertionError("Inactive or carved-out flame leaked: "+bright);
                if(scenario<2)javax.imageio.ImageIO.write(image,"png",Path.of(System.getProperty("java.io.tmpdir"),"qis-fire-preview-"+scenario+".png").toFile());
            }
            System.out.println("Flame GPU pixels passed: luminous cyan, gold, disabled effect and nested cutout");
        } finally {
            GL20.glUseProgram(0);GL30.glBindVertexArray(0);GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,0);
            for(int texture:textures)GL11.glDeleteTextures(texture);
            GL11.glDeleteTextures(output);GL30.glDeleteFramebuffers(fbo);GL30.glDeleteVertexArrays(vao);
            GL20.glDeleteProgram(program);GL20.glDeleteShader(vertex);GL20.glDeleteShader(fragment);GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
    }

    /** 模拟图集遗留的解包状态，验证分配、增量上传和重建纹理都不会读错地址。 */
    private static void verifyTextureUpload() {
        int pbo=GL15.glGenBuffers();
        int[] names={GL11.GL_UNPACK_ALIGNMENT,GL11.GL_UNPACK_ROW_LENGTH,
                GL11.GL_UNPACK_SKIP_ROWS,GL11.GL_UNPACK_SKIP_PIXELS,GL11.GL_UNPACK_SWAP_BYTES};
        int[] dirty={8,1024,17,23,1};
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER,pbo);
            GL15.glBufferData(GL21.GL_PIXEL_UNPACK_BUFFER,16L,GL15.GL_STATIC_DRAW);
            for(int i=0;i<names.length;i++)GL11.glPixelStorei(names[i],dirty[i]);
            for(int cycle=0;cycle<3;cycle++) {
                int texture=GL11.glGenTextures();
                try {
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
                    for(int update=0;update<2;update++) {
                        var data=BufferUtils.createFloatBuffer(16);
                        for(int i=0;i<16;i++)data.put(i+cycle*100+update*20+0.25f);
                        data.flip();
                        GhostTextureUpload.rgba32f(2,2,data,update==0);
                        for(int i=0;i<names.length;i++)if(GL11.glGetInteger(names[i])!=dirty[i])
                            throw new AssertionError("Unpack state not restored: "+names[i]);
                        if(GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING)!=pbo)
                            throw new AssertionError("Unpack buffer binding not restored");
                        var actual=BufferUtils.createFloatBuffer(16);
                        GL11.glGetTexImage(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA,GL11.GL_FLOAT,actual);
                        for(int i=0;i<16;i++)if(actual.get(i)!=data.get(i))
                            throw new AssertionError("Texture upload corrupted at "+i);
                        if(GL11.glGetError()!=GL11.GL_NO_ERROR)throw new AssertionError("Texture upload GL error");
                    }
                } finally {GL11.glDeleteTextures(texture);}
            }
            System.out.println("RGBA32F upload passed: dirty unpack state, PBO, allocation, subimage and recreation");
        } finally {
            for(int i=0;i<names.length;i++)GL11.glPixelStorei(names[i],i==0?4:0);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER,0);GL15.glDeleteBuffers(pbo);
        }
    }
    /** 实际绘制六个像素并回读，验证天空、远景、区域表面和内部相机的遮罩语义。 */
    private static void verifyIsolationVisibility(Path core) {
        String vertexSource="""
                #version 150
                void main() {
                    vec2 p=vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                    gl_Position=vec4(p*2.0-1.0,0.0,1.0);
                }
                """;
        String fragmentSource="""
                #version 150
                #moj_import <qisplan2:isolation_visibility.glsl>
                out vec4 fragColor;
                void main() {
                    int test=int(gl_FragCoord.x);
                    vec3 camera=vec3(0.0),surface=vec3(20.0,0.0,0.0);
                    float depth=0.5;
                    if(test==0)depth=1.0;
                    if(test==2)surface=vec3(11.0,0.0,0.0);
                    if(test==3){camera=vec3(11.0,0.0,0.0);depth=1.0;}
                    if(test==4)surface=vec3(9.99,0.0,0.0);
                    if(test==5)surface=vec3(5.0,0.0,0.0);
                    bool visible=isolationHasVisibleSurface(camera,surface,depth,vec3(10.0,-1.0,-1.0),vec3(12.0,1.0,1.0));
                    fragColor=vec4(visible?1.0:0.0,0.0,0.0,1.0);
                }
                """;
        int vertex=compile(GL20.GL_VERTEX_SHADER,vertexSource,"visibility vertex");
        int fragment=compile(GL20.GL_FRAGMENT_SHADER,preprocess(core,fragmentSource),"visibility fragment");
        int program=GL20.glCreateProgram();int vao=GL30.glGenVertexArrays();
        try {
            GL20.glAttachShader(program,vertex);GL20.glAttachShader(program,fragment);GL20.glLinkProgram(program);
            if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0)throw new AssertionError(GL20.glGetProgramInfoLog(program));
            GL30.glBindVertexArray(vao);GL20.glUseProgram(program);GL11.glViewport(0,0,6,1);
            GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
            var pixels=BufferUtils.createByteBuffer(24);GL11.glReadPixels(0,0,6,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
            int[] expected={0,0,255,255,255,0};
            for(int i=0;i<expected.length;i++)if(Byte.toUnsignedInt(pixels.get(i*4))!=expected[i])
                throw new AssertionError("Isolation visibility case "+i);
            System.out.println("Isolation visibility GPU pixels passed: sky, distant terrain, visible interior, inside camera, boundary and foreground");
        } finally {
            GL20.glUseProgram(0);GL30.glBindVertexArray(0);GL30.glDeleteVertexArrays(vao);
            GL20.glDeleteProgram(program);GL20.glDeleteShader(vertex);GL20.glDeleteShader(fragment);
        }
    }
    /** 使用游戏预处理器与 NeoForge 的实际路径解析，再按资源命名空间读取文件。 */
    private static String preprocess(Path core,String source) {
        return preprocess(core,source,false);
    }
    /** 模拟相对导入的命名空间补全，重现日志中的重复前缀并验证公共 include 可避开它。 */
    private static String preprocess(Path core,String source,boolean completeRelativeNamespace) {
        Path assets=core.toAbsolutePath().getParent().getParent().getParent();
        return String.join("",new GlslPreprocessor() {
            private final Set<String> imported=new HashSet<>();
            @Override public String applyImport(boolean relative,String path) {
                if(completeRelativeNamespace && relative)path="qisplan2:"+path;
                var location=ClientHooks.getShaderImportLocation("shaders/core/",relative,path);
                if(!imported.add(location.toString()))return null;
                Path resource=assets.resolve(location.getNamespace()).resolve(location.getPath());
                try { return Files.readString(resource); }
                catch(IOException failure) { throw new UncheckedIOException("GLSL import: "+location,failure); }
            }
        }.process(source));
    }
    /** 编译失败立即输出驱动报告，避免 Java 编译掩盖 GLSL 错误。 */
    private static int compile(int type,String source,String name) {
        int shader=GL20.glCreateShader(type);GL20.glShaderSource(shader,source);GL20.glCompileShader(shader);
        if(GL20.glGetShaderi(shader,GL20.GL_COMPILE_STATUS)==0)throw new AssertionError(name+": "+GL20.glGetShaderInfoLog(shader));
        return shader;
    }
}
