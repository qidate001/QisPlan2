#moj_import <qisplan2:effects/paper.glsl>
void qisPaintingEmission(DomainView view,vec4 settings,vec4 state,inout vec3 result){
    result=paperWorld(result,view.origin,view.direction,view.span.x,view.visible,settings.y>0.5);
}
