package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomainManager;
import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.system.MemoryUtil;
import java.util.*;

/** 标准鬼域空间数据纹理。按真实实例生成，无厉鬼类型分支，也没有固定鬼域数量上限。 */
public final class GhostDomainConflictTextures {
    private GhostDomainConflictTextures() {}

    private static int geometry,cuts;
    private static GhostDomainConflict.Result prepared;
    private static float[] geometryData=new float[0];
    private static float[] cutData=new float[0];
    private static List<UUID> ids=List.of();
    private static final Map<Integer,float[]> uploaded=new HashMap<>();
    private static final Map<Integer,Integer> widths=new HashMap<>();
    /** 退出世界时释放共享纹理；只允许渲染线程调用。 */
    public static void clear() {
        if (geometry != 0) RenderSystem.deleteTexture(geometry);
        if (cuts != 0) RenderSystem.deleteTexture(cuts);
        geometry = cuts = 0;
        ids = List.of();
        prepared=null; geometryData=new float[0]; cutData=new float[0];
        uploaded.clear();
        widths.clear();
        DomainAtmosphereRenderer.INSTANCE.clear();
    }
    /** GPU 数据行的稳定顺序，批量效果必须使用同一顺序。 */
    public static List<UUID> domainIds() { return ids; }
    /** 每帧准备一次，所有后处理效果共用；保存纹理状态避免污染颜色/深度采样器。 */
    public static void prepare() {
        var result=ClientGhostDomainManager.conflict();
        var nodes=result.nodes();
        int count=nodes.size();
        if(result!=prepared) {
            ids=nodes.stream().map(GhostDomainConflict.Node::id).toList();
            geometryData=new float[count*8]; cutData=new float[count*count*4];
            Map<UUID,Integer> sources=new HashMap<>();
            int offset=0;
            // 来源分组必须稳定且无 UUID 浮点精度损失。
            for(var node:nodes) {
                geometryData[offset++]=(float)node.center().x;
                geometryData[offset++]=(float)node.center().y;
                geometryData[offset++]=(float)node.center().z;
                offset++;
                geometryData[offset++]=(float)node.strength();
                double radius=result.radius(node.id());
                geometryData[offset++]=radius>0?(float)(result.core(node.id())/radius):0;
                geometryData[offset++]=node.shape();
                geometryData[offset++]=sources.computeIfAbsent(node.source(),ignored->sources.size());
            }
            offset=0;
            for(var owner:nodes)for(var other:nodes) {
                cutData[offset++]=result.cuts(owner.id(),other.id())?1:0;
                cutData[offset++]=owner.sameSpace(other) && owner.strength()==other.strength()?1:0;
                boolean mutual=result.cuts(owner.id(),other.id()) && result.cuts(other.id(),owner.id());
                cutData[offset++]=mutual && owner.strength()>other.strength()?1:0;
                cutData[offset++]=mutual && owner.strength()<other.strength()?1:0;
            }
            prepared=result;
        }
        if(count==0)return;
        // 开合动画只更新半径，不重建关系矩阵；静止帧不分配本地缓冲或上传纹理。
        for(int i=0;i<count;i++) {
            var domain=ClientGhostDomainManager.get(ids.get(i));
            geometryData[i*8+3]=domain==null?0:(float)domain.getRenderRadius();
        }
        boolean geometryChanged=!Arrays.equals(uploaded.get(geometry),geometryData);
        boolean cutsChanged=!Arrays.equals(uploaded.get(cuts),cutData);
        if(!geometryChanged && !cutsChanged)return;
        int active=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            if(geometryChanged)geometry=upload(geometry,2,count,geometryData);
            if(cutsChanged)cuts=upload(cuts,count,count,cutData);
        } finally {
            RenderSystem.bindTexture(previous);RenderSystem.activeTexture(active);
        }
    }
    /** 仅变化时分配上传缓冲；浮点纹理保留世界坐标精度，最近邻读取离散数据。 */
    private static int upload(int texture,int width,int height,float[] values){
        if(texture==0)texture=GL11.glGenTextures();
        float[] previous=uploaded.get(texture);
        RenderSystem.bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
        boolean reuse=previous!=null&&previous.length==values.length&&widths.getOrDefault(texture,0)==width;
        var data=MemoryUtil.memAllocFloat(values.length);
        try {
            data.put(values).flip();
            GhostTextureUpload.rgba32f(width,height,data,!reuse);
        } finally { MemoryUtil.memFree(data); }
        uploaded.put(texture,values.clone());widths.put(texture,width);return texture;
    }
    /** 标准着色器使用共享契约，专属前缀仍由效果自身负责。 */
    public static void bind(ShaderInstance shader,UUID domain){
        shader.setSampler("DomainConflictGeometry",geometry);shader.setSampler("DomainConflictCuts",cuts);
        var count=shader.getUniform("DomainConflictCount");if(count!=null)count.set(ids.size());
        var index=shader.getUniform("DomainConflictIndex");if(index!=null)index.set(ids.indexOf(domain));
    }
}
