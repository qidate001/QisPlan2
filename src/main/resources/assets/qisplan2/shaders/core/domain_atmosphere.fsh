#version 150
#moj_import <qisplan2:domain_conflict.glsl>
uniform sampler2D DiffuseSampler;
uniform sampler2D MainDepthSampler;
uniform sampler2D RegionIdentity;
uniform sampler2D AtmosphereData;
uniform mat4 InverseProjection;
uniform mat4 InverseView;
uniform vec3 CameraPos;
uniform float Time;
uniform int BatchOffset;
uniform int BatchCount;
in vec2 texCoord;
out vec4 fragColor;

// 批大小与 Java 一致；超过此数自动续批，不丢弃鬼域。
const int BATCH_SIZE=32;
vec3 worldPosition(vec2 xy, float z) {
    vec4 view=InverseProjection*vec4(xy,z,1.0);
    view/=view.w;
    vec4 world=InverseView*view;
    return world.xyz/world.w+CameraPos;
}
/* PIPELINE */
void main() {
    vec4 scene=texture(DiffuseSampler,texCoord);
    float depth=texture(MainDepthSampler,texCoord).r;
    float region=texture(RegionIdentity,texCoord).r;
    vec2 xy=texCoord*2.0-1.0;
    vec3 origin=worldPosition(xy,-1.0);
    vec3 direction=normalize(worldPosition(xy,1.0)-origin);
    float distance=max(0.0,dot(worldPosition(xy,depth*2.0-1.0)-origin,direction));
    DomainState states[BATCH_SIZE];
    vec2 intervals[BATCH_SIZE];
    float start=distance, end=0.0;
    for(int slot=0;slot<BatchCount;slot++) {
        int index=BatchOffset+slot;
        vec4 color=texelFetch(AtmosphereData,ivec2(0,index),0);
        prepareDomain(index,states[slot]);
        intervals[slot]=vec2(distance,0.0);
        if(abs(color.a-region)>.001 || texelFetch(AtmosphereData,ivec2(1,index),0).y<=0.0)continue;
        vec2 span=qisDomainInterval(index,origin,direction);
        span=vec2(max(0.0,span.x),min(distance,span.y));
        if(span.y<=span.x)continue;
        intervals[slot]=span;
        start=min(start,span.x); end=max(end,span.y);
    }
    if(end<=start){fragColor=scene;return;}
    // 每段边界只寻找一次，所有颜色/雾表现共享积分，不按表现重复裁剪。
    float cursor=start;
    for(int step=0;step<DomainConflictCount*2+2 && cursor<end;step++) {
        float next=end;
        for(int index=0;index<DomainConflictCount;index++) {
            vec2 span=qisDomainInterval(index,origin,direction);
            if(span.x>cursor+0.00001)next=min(next,span.x);
            if(span.y>cursor+0.00001)next=min(next,span.y);
        }
        float middle=(cursor+next)*0.5;
        vec3 point=origin+direction*middle;
        // 常见的单批场景：每段只计算一次各域归属，多个域求权重时复用。
        // 大场景继续使用无数量截断的公共契约，其他批的空间仍参与裁决。
        bool owned[BATCH_SIZE];
        if(DomainConflictCount<=BATCH_SIZE)
            for(int index=0;index<DomainConflictCount;index++)owned[index]=qisDomainOwns(index,point);
        for(int slot=0;slot<BatchCount;slot++) {
            if(middle<intervals[slot].x || middle>intervals[slot].y)continue;
            int index=BatchOffset+slot;
            float weight=0.0;
            if(DomainConflictCount>BATCH_SIZE)weight=qisDomainWeightFor(index,point);
            else if(owned[index]) {
                vec4 own=texelFetch(DomainConflictGeometry,ivec2(1,index),0);
                float total=0.0; int count=0;
                for(int other=0;other<DomainConflictCount;other++) {
                    if(!owned[other])continue;
                    vec4 properties=texelFetch(DomainConflictGeometry,ivec2(1,other),0);
                    if(texelFetch(DomainConflictCuts,ivec2(other,index),0).g>0.5
                            && (other==index || properties.w!=own.w) && abs(properties.y-own.y)<0.5) {
                        total+=properties.x; count++;
                    }
                }
                weight=total>0.0?own.x/total:1.0/float(max(1,count));
            }
            accumulateDomain(index,origin,direction,vec2(cursor,next),weight,states[slot]);
        }
        cursor=next;
    }
    vec3 result=scene.rgb;
    for(int slot=0;slot<BatchCount;slot++)
        result=composeDomain(BatchOffset+slot,origin,direction,intervals[slot],states[slot],result);
    fragColor=vec4(result,scene.a);
}
