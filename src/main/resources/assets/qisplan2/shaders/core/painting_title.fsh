#version 150
uniform sampler2D Glyphs;
uniform vec4 Title; // seconds, atlas width in font units, caption scale, name scale
in vec2 point;
out vec4 fragColor;

float hash(vec2 p){
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noiseAt(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),
               mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}

float glyph(vec2 p,float row,float scale){
    vec2 uv=p/scale;
    if(abs(uv.y)>7.8 || abs(uv.x)>.5*Title.y)return 0.;
    return texture(Glyphs,vec2(.5+uv.x/Title.y,row-uv.y/32.)).a;
}

float segment(vec2 p,vec2 a,vec2 b){
    vec2 d=b-a;
    return length(p-a-d*clamp(dot(p-a,d)/dot(d,d),0.,1.));
}

float stroke(float dist,float radius){
    float aa=max(.32,.58*fwidth(dist));
    return 1.-smoothstep(radius-aa,radius+aa,dist);
}

// Mirrored brush tips, a suspended lozenge and two fine tapering rules.
float ornament(vec2 p,float t){
    p.x=abs(p.x);
    float x=p.x, y=p.y;
    float tip=segment(p,vec2(0.,1.),vec2(5.,8.));
    tip=min(tip,segment(p,vec2(5.,8.),vec2(.0,18.)));
    float stamp=stroke(tip,.69);
    float bow=abs(length(max(vec2(33.-x,22.-y),vec2(0.)))-22.);
    float hook=segment(p,vec2(11.,22.),vec2(0.,35.));
    float rail=stroke(y>22.?hook:min(bow,hook),mix(1.32,.54,smoothstep(0.,105.,x)));
    rail*=1.-smoothstep(175.,236.,x);
    float echo=segment(p,vec2(23.,12.),vec2(18.,24.));
    echo=min(echo,segment(p,vec2(18.,24.),vec2(5.,42.)));
    float filigree=stroke(echo,.58)*(1.-smoothstep(31.,43.,y));
    float wave=5.4+3.1*sin((x-77.)*.44)*(1.-smoothstep(76.,109.,x));
    float fine=stroke(abs(y-wave),.54)*smoothstep(69.,80.,x)*(1.-smoothstep(153.,221.,x));
    float bead=stroke(abs(x-63.)+abs(y-5.4)*.72,1.42);
    float trace=smoothstep(.28,.73,t-.006*max(y,0.));
    float reach=253.*(1.-pow(1.-smoothstep(.43,1.19,t),2.));
    float pen=1.-smoothstep(reach-20.,reach+1.,x);
    float shape=max(max(rail,filigree),max(fine,bead));
    return max(stamp*smoothstep(.27,.57,t),shape*trace*pen);
}

vec2 layers(vec2 p,float t){
    float lift=smoothstep(.76,1.45,t);
    float label=glyph(p+vec2(0.,57.*lift),.75,Title.z)*smoothstep(.0,.4,t);
    float rule=23.+7.*lift;
    float motif=ornament(p-vec2(0.,rule),t);
    float show=smoothstep(.98,1.66,t);
    float name=0.;
    if(show>0. && p.y<rule-2.){
        vec2 d=p-vec2(0.,rule+20.-51.*show);
        name=max(glyph(d,.25,Title.w),glyph(d-vec2(.25*Title.w,0.),.25,Title.w));
        name*=smoothstep(.0,.77,show);
    }
    return vec2(max(label,name),motif);
}

void main(){
    float t=Title.x;
    vec2 p=point;
    float vanish=smoothstep(3.41,4.6,t);
    float keep=1.;
    if(vanish>0.){
        float n=.52*noiseAt(p/vec2(11.,17.))+.32*noiseAt(p/4.7)+.16*noiseAt(p/1.6);
        float front=1.42*vanish-.17-.0018*p.y;
        keep=smoothstep(front-.065,front+.065,n);
        p.y+=vanish*vanish*(4.+13.*n);
        p.x+=vanish*(n-.5)*6.;
    }
    vec2 ink=layers(p,t);
    vec2 shade=layers(p-vec2(1.2,1.85),t);
    float foreground=max(ink.x,ink.y);
    float shadow=max(shade.x,shade.y*.76)*.86;
    float alpha=foreground+shadow*(1.-foreground);
    vec3 ivory=mix(vec3(.83,.89,.87),vec3(1.,.985,.938),ink.x);
    vec3 color=mix(vec3(.028,.033,.038),ivory,foreground/max(.001,alpha));
    fragColor=vec4(color,alpha*keep*(1.-smoothstep(4.22,4.6,t)));
}
