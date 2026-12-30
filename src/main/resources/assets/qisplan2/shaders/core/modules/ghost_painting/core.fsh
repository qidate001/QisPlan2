#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D MainDepthSampler;
uniform mat4 InverseProjection;
uniform mat4 InverseView;
in vec2 texCoord;
out vec4 fragColor;
#moj_import <qisplan2:modules/ghost_painting/paper.glsl>
vec3 worldPosition(vec2 xy, float z) {
    vec4 view=InverseProjection*vec4(xy,z,1.0);
    view/=view.w;
    vec4 world=InverseView*view;
    return world.xyz/world.w;
}

void main(){
    vec4 scene=texture(DiffuseSampler,texCoord);
    vec2 xy=texCoord*2.0-1.0;
    vec3 origin=worldPosition(xy,-1.0);
    vec3 ray=worldPosition(xy,texture(MainDepthSampler,texCoord).r*2.0-1.0)-origin;
    float reach=max(length(ray),.00001);
    vec3 color=paperTone(scene.rgb,reach);
    fragColor=vec4(vec3(dot(color,vec3(.299,.587,.114))),scene.a);
}
