package ru.mcapex.mod.forge;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class ApexI18n {
    private static final Map<String,String> EN=load();
    private static Map<String,String> load(){Map<String,String> result=new HashMap<String,String>();try(Reader r=new InputStreamReader(ApexI18n.class.getResourceAsStream("/i18n/en.json"),StandardCharsets.UTF_8)){for(Map.Entry<String,JsonElement> row:new JsonParser().parse(r).getAsJsonObject().entrySet())result.put(row.getKey(),row.getValue().getAsString());}catch(Exception e){System.err.println("APEX: English translations could not be loaded: "+e);}return result;}
    private static String locale="ru";
    static void setLanguage(String value){locale=value.equals("en")?"en":"ru";}
    static String language(){return locale;}
    static String tr(String value){return language().equals("en")&&EN.containsKey(value)?EN.get(value):value;}
}
