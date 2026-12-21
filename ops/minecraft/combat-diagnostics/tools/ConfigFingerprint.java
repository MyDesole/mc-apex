import java.nio.file.*;
import java.util.*;
import com.google.gson.Gson;
import org.yaml.snakeyaml.Yaml;

/** Ignore serialization order/comments; compare the actual settings read by the server. */
public final class ConfigFingerprint {
    static Object normalized(Object value){
        if(value instanceof Map){
            TreeMap<String,Object> result=new TreeMap<>();
            for(Object entry:((Map<?,?>)value).entrySet()){
                Map.Entry<?,?> item=(Map.Entry<?,?>)entry;result.put(String.valueOf(item.getKey()),normalized(item.getValue()));
            }return result;
        }
        if(value instanceof List){List<Object> out=new ArrayList<>();for(Object item:(List<?>)value)out.add(normalized(item));return out;}
        return value;
    }
    public static void main(String[] args)throws Exception{
        Map<String,Object> out=new TreeMap<>();
        for(String name:args){
            Path p=Paths.get(name);if(!Files.exists(p))continue;
            Object content;
            if(name.endsWith(".properties")){
                Properties properties=new Properties();try(var in=Files.newInputStream(p)){properties.load(in);}
                content=properties;
            }else try(var in=Files.newInputStream(p)){content=new Yaml().load(in);}
            out.put(p.toAbsolutePath().toString(),normalized(content));
        }
        System.out.println(new Gson().toJson(out));
    }
}
