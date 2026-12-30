#moj_import <qisplan2:modules/ghost_mist/mist_path.glsl>

void qisMistComposite(DomainView view,vec4 settings,vec4 state,inout DomainSurface surface){
    float variation=1.0,fogLight=1.0;
    if(settings.y>0.0){
        vec3 p=view.origin+view.direction*(view.span.x+min((view.span.y-view.span.x)*.55,18.0));
        float bend=sin(dot(p,vec3(.19,.14,.23))+Time*.13);
        float band=sin(dot(p,vec3(.27,.83,-.21))+bend*1.35-Time*.19);
        variation+=settings.y*(.24*band+.13*bend);
        fogLight+=settings.y*(.060*band+.032*bend-.055);
    }
    float fog=qisDomainFog(state.x,settings.x,variation);
    surface.color*=mix(1.0,fogLight,fog);
    surface.transmission*=1.0-fog;
}
