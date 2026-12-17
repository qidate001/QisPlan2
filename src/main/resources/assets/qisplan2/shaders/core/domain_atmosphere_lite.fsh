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

vec3 worldPosition(vec2 xy, float z) {
    vec4 view=InverseProjection*vec4(xy,z,1.0);
    view/=view.w;
    vec4 world=InverseView*view;
    return world.xyz/world.w+CameraPos;
}
/* PIPELINE */
// 移动端逐个累积光学贡献，不保留每像素的批量数组，也不执行体积噪声。
void main() {
    vec4 scene=texture(DiffuseSampler,texCoord);
    float depth=texture(MainDepthSampler,texCoord).r;
    float region=texture(RegionIdentity,texCoord).r;
    vec2 xy=texCoord*2.0-1.0;
    vec3 origin=worldPosition(xy,-1.0);
    vec3 ray=worldPosition(xy,depth*2.0-1.0)-origin;
    float reach=length(ray);
    if(reach<=0.00001){fragColor=scene;return;}
    vec3 direction=ray/reach;
    for(int slot=0;slot<BatchCount;slot++){
        int index=BatchOffset+slot;
        vec4 color=texelFetch(AtmosphereData,ivec2(0,index),0);
        if(abs(color.a-region)>.001 || texelFetch(AtmosphereData,ivec2(1,index),0).y<=0.0)continue;
        vec2 span=qisDomainInterval(index,origin,direction);
        float start=max(0.0,span.x),end=min(reach,span.y);
        if(end<=start)continue;
        DomainState state;
        prepareDomain(index,state);
        if(DomainConflictCount<=1){
            accumulateDomain(index,origin,direction,vec2(start,end),1.0,state);
        }else{
            float cursor=start;
            for(int step=0;step<DomainConflictCount*2+2 && cursor<end;step++){
                float next=end;
                for(int other=0;other<DomainConflictCount;other++){
                    vec2 interval=qisDomainInterval(other,origin,direction);
                    if(interval.x>cursor+.00001)next=min(next,interval.x);
                    if(interval.y>cursor+.00001)next=min(next,interval.y);
                }
                float weight=qisDomainWeightFor(index,origin+direction*((cursor+next)*.5));
                accumulateDomain(index,origin,direction,vec2(cursor,next),weight,state);
                cursor=next;
            }
        }
        scene.rgb=composeDomain(index,origin,direction,vec2(start,end),state,scene.rgb);
    }
    fragColor=scene;
}
