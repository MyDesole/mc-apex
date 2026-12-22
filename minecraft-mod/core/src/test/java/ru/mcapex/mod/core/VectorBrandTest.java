package ru.mcapex.mod.core;
import java.nio.file.*;import java.awt.image.BufferedImage;
public class VectorBrandTest {
 public static void main(String[] args)throws Exception{
  VectorBrand vector=new VectorBrand(new String(Files.readAllBytes(Paths.get(args[0])),"UTF-8"));
  for(int size:new int[]{8,16,24,32,88,256}){
   BufferedImage icon=vector.render(size,true);int coverage=0;
   for(int y=0;y<size;y++)for(int x=0;x<size;x++){int pixel=icon.getRGB(x,y);if((pixel>>>24)>128){coverage++;if((pixel&0xFFFFFF)!=0xFFFFFF)throw new AssertionError("Tab icon must be monochrome");}}
   if(coverage<size*size*.20||coverage>size*size*.75)throw new AssertionError("Unreadable logo coverage "+size+" "+coverage);
  }
  boolean rejected=false;try{vector.render(0,true);}catch(IllegalArgumentException e){rejected=true;}if(!rejected)throw new AssertionError("Unbounded texture allocation");
  System.out.println("VECTOR_BRAND_RESOLUTIONS_PASS");
 }
}
