#moj_import <qisplan2:modules/ghost_painting/paper.glsl>
void qisPaintingEmission(DomainView view,vec4 settings,vec4 state,inout vec3 result){
    result=paperTone(result,view.visible);
}
