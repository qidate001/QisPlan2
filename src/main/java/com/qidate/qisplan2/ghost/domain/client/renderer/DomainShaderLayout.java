package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect.Fragment;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect.Stage;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 资源重载时建立布局。参数列和 GLSL 调用来自同一份声明，不依赖模块注册顺序。 */
public final class DomainShaderLayout {
    private final Map<Fragment,Integer> columns=new LinkedHashMap<>();

    /** 每个前缀只允许一种实现；不同画质有各自的布局。 */
    public DomainShaderLayout(Collection<? extends GhostDomainVisualEffect> effects){
        var sorted=new TreeMap<String,Fragment>();
        for(var effect:effects){
            var part=effect.fragment();
            var other=sorted.putIfAbsent(part.prefix(),part);
            if(other!=null && !other.equals(part))
                throw new IllegalArgumentException("Conflicting shader fragments: "+other+" / "+part);
        }
        for(var part:sorted.values())columns.put(part,2+columns.size());
    }

    /** 参数纹理按空间逐行存放，前两列为框架公共信息。 */
    public int width(){return 2+columns.size();}
    public Set<Fragment> fragments(){return java.util.Collections.unmodifiableSet(columns.keySet());}

    /** 相同片段合并到同一列，未声明的参数保持为零。 */
    public void merge(float[] data,int row,GhostDomainVisualEffect effect,int layers,double strength){
        int offset=row+4*columns.get(effect.fragment());
        effect.merge(data,offset,layers,strength);
        if(data[offset]>0)data[row+5]=1;
    }

    /** 组合指定片段。专用程序和全集程序共用纹理布局，只省去未选中的 GLSL 代码。 */
    public String compose(String template,String pipeline,Set<Fragment> selected){
        if(!columns.keySet().containsAll(selected))throw new IllegalArgumentException("Unknown shader fragment");
        var declarations=new StringBuilder();
        var state=new StringBuilder();
        var prepare=new StringBuilder();
        var volume=new StringBuilder();
        var composite=new StringBuilder();
        var emission=new StringBuilder();
        columns.forEach((part,column)->{
            if(!selected.contains(part))return;
            declarations.append("#moj_import <").append(part.file()).append(">\n");
            String name=part.prefix();
            String value="state."+name;
            state.append("vec4 ").append(name).append(";\n");
            prepare.append(value).append("=vec4(0.0);\n");
            String begin="{vec4 p=texelFetch(AtmosphereData,ivec2("+column+",index),0);if(p.x>0.0)"+name;
            if(part.stages().contains(Stage.PREPARE))prepare.append(begin+"Prepare(p,"+value+");}\n");
            if(part.stages().contains(Stage.VOLUME))volume.append(begin+"Volume(seg,p,"+value+");}\n");
            if(part.stages().contains(Stage.COMPOSITE))composite.append(begin+"Composite(view,p,"+value+",surface);}\n");
            if(part.stages().contains(Stage.EMISSION))emission.append(begin+"Emission(view,p,"+value+",result);}\n");
        });
        String source=insert(pipeline,"STATE",state);
        source=insert(source,"DEFINITIONS",declarations);
        source=insert(source,"PREPARE",prepare);
        source=insert(source,"VOLUME",volume);
        source=insert(source,"COMPOSITE",composite);
        source=insert(source,"EMISSION",emission);
        return insert(template,"PIPELINE",source);
    }

    /** 有界预热。只给前三列的组合生成专用程序，其他任意列仍可使用全集程序。 */
    public Map<Integer,Set<Fragment>> variants(){
        var result=new LinkedHashMap<Integer,Set<Fragment>>();
        var parts=columns.keySet().stream().limit(3).toList();
        for(int mask=1;mask<(1<<parts.size());mask++){
            var selected=new LinkedHashSet<Fragment>();
            for(int i=0;i<parts.size();i++)if((mask&(1<<i))!=0)selected.add(parts.get(i));
            if(selected.size()<columns.size())result.put(mask,Set.copyOf(selected));
        }
        return result;
    }

    /** 只按参与绘制的效果集合选程序。零表示无需专用程序，额外列绝不会被截断。 */
    public int batchKey(float[] data,int first,int limit){
        int stride=width()*4, mask=0;
        for(int row=first*stride;row<limit*stride;row+=stride){
            for(int column=2;column<width();column++){
                if(data[row+4*column]<=0)continue;
                if(column>=5)return 0;
                mask|=1<<(column-2);
            }
        }
        return mask;
    }

    /** 资源包漏掉或重复插槽时明确报错，避免无声丢失效果。 */
    private static String insert(String source,String key,CharSequence replacement){
        String token="/* "+key+" */";
        if(!source.contains(token)||source.indexOf(token)!=source.lastIndexOf(token))
            throw new IllegalArgumentException("Expected one domain shader slot "+token);
        return source.replace(token,replacement);
    }
}
