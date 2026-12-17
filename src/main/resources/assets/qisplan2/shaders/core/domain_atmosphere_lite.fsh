#version 150
#moj_import <qisplan2:domain_fog.glsl>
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
        vec4 optical=texelFetch(AtmosphereData,ivec2(1,index),0);
        if(abs(color.a-region)>.001 || (optical.x<=0.0 && optical.y<=0.0))continue;
        vec2 span=qisDomainInterval(index,origin,direction);
        float start=max(0.0,span.x),end=min(reach,span.y);
        if(end<=start)continue;
        float visible=end-start;
        float nearestSq=1e30;
        if(DomainConflictCount>1)
            visible=qisConflictPath(index,origin,direction,start,end,optical.y>0.0,nearestSq);
        if(visible<=0.0)continue;
        vec4 geometry=texelFetch(DomainConflictGeometry,ivec2(0,index),0);
        float tint=optical.x*clamp(visible*.8/max(geometry.w,.0001),0.0,1.0);
        float fog=0.0, fogLight=1.0;
        if(optical.y>0.0){
            if(DomainConflictCount<=1){
                float shape=texelFetch(DomainConflictGeometry,ivec2(1,index),0).z;
                nearestSq=qisSegmentRadiusSq(origin-geometry.xyz,direction,shape,start,end);
            }
            // 轻量模式只算两条缓慢漂移的波形，避免三维噪声和额外纹理。
            float variation=1.0;
            if(optical.z>0.0){
                vec3 p=origin+direction*(start+min((end-start)*.55,18.0));
                float bend=sin(dot(p,vec3(.19,.14,.23))+Time*.13);
                float band=sin(dot(p,vec3(.27,.83,-.21))+bend*1.35-Time*.19);
                variation+=optical.z*(.24*band+.13*bend);
                fogLight+=optical.z*(.060*band+.032*bend-.055);
            }
            fog=qisDomainFog(visible,optical.y,variation,geometry.w,sqrt(nearestSq),optical.w);
        }
        float visibility=1.0-texelFetch(AtmosphereData,ivec2(2,index),0).w;
        scene.rgb=mix(scene.rgb,color.rgb*mix(1.0,fogLight,fog),visibility*(1.0-(1.0-tint)*(1.0-fog)));
    }
    fragColor=scene;
}
