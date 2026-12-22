package ru.mcapex.mod.core;
/** A one-block clutch window using the discrete vertical movement of Java 1.8. */
public final class MlgPhysics {
 private MlgPhysics(){}
 public static boolean window(double height,double velocity){if(!Double.isFinite(height)||!Double.isFinite(velocity)||height<=0||height>512)return false;double y=height;for(int tick=0;tick<600;tick++){y+=velocity;velocity=(velocity-.08)*.98;if(y>0&&y<1)return true;if(y<=0)return false;}return false;}
 public static String choice(double height,double jumpVelocity){boolean walk=window(height,0),jump=window(height,jumpVelocity);return walk&&jump?"Оба":walk?"Сойти":jump?"Прыгнуть":"Нет окна";}
}
