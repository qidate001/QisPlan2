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

// 批大小与 Java 一致；超过此数自动续批，不丢弃鬼域。
const int BATCH_SIZE=32;
vec3 worldPosition(vec2 xy, float z) {
    vec4 view=InverseProjection*vec4(xy,z,1.0);
    view/=view.w;
    vec4 world=InverseView*view;
    return world.xyz/world.w+CameraPos;
}
float hash(vec3 p) {

    return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453123);
}


/*
 * =========================================================
 * Value Noise
 * =========================================================
 */
float noise(vec3 p) {

    vec3 i = floor(p);

    vec3 f = fract(p);

    f = f * f * (3.0 - 2.0 * f);

    float n000 =
        hash(i + vec3(0.0, 0.0, 0.0));

    float n100 =
        hash(i + vec3(1.0, 0.0, 0.0));

    float n010 =
        hash(i + vec3(0.0, 1.0, 0.0));

    float n110 =
        hash(i + vec3(1.0, 1.0, 0.0));

    float n001 =
        hash(i + vec3(0.0, 0.0, 1.0));

    float n101 =
        hash(i + vec3(1.0, 0.0, 1.0));

    float n011 =
        hash(i + vec3(0.0, 1.0, 1.0));

    float n111 =
        hash(i + vec3(1.0, 1.0, 1.0));

    float nx00 =
        mix(n000, n100, f.x);

    float nx10 =
        mix(n010, n110, f.x);

    float nx01 =
        mix(n001, n101, f.x);

    float nx11 =
        mix(n011, n111, f.x);

    float nxy0 =
        mix(nx00, nx10, f.y);

    float nxy1 =
        mix(nx01, nx11, f.y);

    return mix(nxy0, nxy1, f.z);
}


// 三次噪声分别分配给宽雾团、倾斜的中层雾带和较近的薄纱。
// 以世界坐标为锚点，近层取样距离更短，移动视角时两层产生视差。
float mistBands(vec3 origin,vec3 direction,vec2 span) {
    float lengthInFog=span.y-span.x;
    vec3 farPoint=origin+direction*(span.x+min(lengthInFog*.64,27.0));
    vec3 nearPoint=origin+direction*(span.x+min(lengthInFog*.29,8.0));
    float cloud=noise(farPoint*.065+Time*vec3(.018,-.007,.011));
    float slope=dot(farPoint,vec3(.34,1.0,-.27));
    float band=noise(vec3(farPoint.x*.043+Time*.026,slope*.29+cloud*.84-Time*.039,farPoint.z*.055));
    float veil=noise(vec3(nearPoint.x*.13-Time*.041,
            dot(nearPoint,vec3(-.16,.62,.22))+band*.66+Time*.054,nearPoint.z*.10));
    return smoothstep(.19,.81,cloud*.28+band*.47+veil*.25);
}

// 稀疏、向上流动的火舌；两次低频噪声扭曲细长的火幕，不用整屏绿色雾代替火焰。
vec2 flameField(vec3 point, vec4 geometry, vec3 settings) {
    vec3 p=point*settings.y;
    p.y-=Time*settings.z*.8;
    float warp=noise(p*vec3(.62,.24,.62));
    float strand=noise(p*vec3(1.6,.32,1.6)+vec3(warp*2.1,0.0,warp*1.7));
    float tongue=pow(max(0.0,1.0-abs(strand-.56)*7.5),3.0);
    float rise=.5+.5*sin(p.y*2.0+warp*9.0);
    tongue*=smoothstep(.22,.85,rise);
    // 三维边界噪声和渐隐：从任何方向看都不出现规则的有色球壳。
    float edge=1.0-smoothstep(.72,.98,length(point-geometry.xyz)/max(geometry.w,.001));
    float cloud=smoothstep(.30,.69,warp);
    return vec2(tongue, pow(tongue,.4)*.12)*cloud*edge*settings.x;
}

void main() {
    vec4 scene=texture(DiffuseSampler,texCoord);
    float depth=texture(MainDepthSampler,texCoord).r;
    float region=texture(RegionIdentity,texCoord).r;
    vec2 xy=texCoord*2.0-1.0;
    vec3 origin=worldPosition(xy,-1.0);
    vec3 direction=normalize(worldPosition(xy,1.0)-origin);
    float distance=max(0.0,dot(worldPosition(xy,depth*2.0-1.0)-origin,direction));
    vec2 paths[BATCH_SIZE]; // 有效光程、可见区间到源头的最小距离平方
    vec2 flames[BATCH_SIZE];
    vec2 intervals[BATCH_SIZE];
    float start=distance, end=0.0;
    for(int slot=0;slot<BatchCount;slot++) {
        int index=BatchOffset+slot;
        vec4 color=texelFetch(AtmosphereData,ivec2(0,index),0);
        vec4 optical=texelFetch(AtmosphereData,ivec2(1,index),0);
        paths[slot]=vec2(0.0,1e30);
        flames[slot]=vec2(0.0);
        intervals[slot]=vec2(distance,0.0);
        if(abs(color.a-region)>0.001 || (optical.x<=0.0 && optical.y<=0.0 && texelFetch(AtmosphereData,ivec2(2,index),0).x<=0.0))continue;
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
            paths[slot].x+=(next-cursor)*weight;
            if(weight>0.0 && texelFetch(AtmosphereData,ivec2(1,index),0).y>0.0){
                vec3 offset=origin-texelFetch(DomainConflictGeometry,ivec2(0,index),0).xyz;
                float shape=texelFetch(DomainConflictGeometry,ivec2(1,index),0).z;
                paths[slot].y=min(paths[slot].y,qisSegmentRadiusSq(offset,direction,shape,cursor,next));
            }
            vec3 fire=texelFetch(AtmosphereData,ivec2(2,index),0).xyz;
            if(weight>0.0 && fire.x>0.0) {
                vec4 geometry=texelFetch(DomainConflictGeometry,ivec2(0,index),0);
                vec2 light=vec2(0.0);
                // 只在真实归属片段采样；被内层鬼域挖去的空间绝不泄露外层火光。
                // 固定六个采样，不随半径和强度增加步数。
                for(int sampleIndex=0;sampleIndex<6;sampleIndex++) {
                    float t=mix(cursor,next,(float(sampleIndex)+.5)/6.0);
                    light+=flameField(origin+direction*t,geometry,fire);
                }
                flames[slot]+=light/6.0*(1.0-exp(-(next-cursor)*.055))*weight;
            }
        }
        cursor=next;
    }
    vec3 result=scene.rgb;
    for(int slot=0;slot<BatchCount;slot++) {
        float visibleLength=paths[slot].x;
        if(visibleLength<=0.0)continue;
        int index=BatchOffset+slot;
        vec4 geometry=texelFetch(DomainConflictGeometry,ivec2(0,index),0);
        vec4 optical=texelFetch(AtmosphereData,ivec2(1,index),0);
        float tint=optical.x*clamp(visibleLength/max(geometry.w*2.0,0.0001)*1.6,0.0,1.0);
        float fog=0.0;
        float fogLight=1.0;
        if(optical.y>0.0) {
            float variation=1.0;
            if(optical.z>0.0) {
                float bands=mistBands(origin,direction,intervals[slot]);
                variation=mix(1.0,.48+bands*1.04,optical.z);
                // 浓雾中透射率趋近零，仍要保留雾本身的明暗起伏。
                fogLight=mix(1.0,.82+.23*bands,optical.z);
            }
            fog=qisDomainFog(visibleLength,optical.y,variation,geometry.w,sqrt(paths[slot].y),optical.w);
        }
        // 同一融合空间只混色一次，染色和雾的透射率相乘。
        float opacity=1.0-(1.0-tint)*(1.0-fog);
        vec3 color=texelFetch(AtmosphereData,ivec2(0,index),0).rgb;
        // 单独混合当前来源，已经绘制的其他鬼域不参与淡化。
        vec3 previous=result;
        result=mix(result,color*mix(1.0,fogLight,fog),opacity);
        // 发光亮核和宽软辉光直接合成，不额外复制帧缓冲或执行全屏模糊。
        float core=clamp(flames[slot].x*2.8,0.0,.9);
        vec3 hot=mix(color,vec3(1.0),.45)*core+color*min(flames[slot].y*2.5,.35);
        result=mix(result*(1.0-core*.3)+hot,previous,texelFetch(AtmosphereData,ivec2(2,index),0).w);
    }
    fragColor=vec4(result,scene.a);
}
