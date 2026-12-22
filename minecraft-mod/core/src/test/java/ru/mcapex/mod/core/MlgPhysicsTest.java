package ru.mcapex.mod.core;
public class MlgPhysicsTest {
 public static void main(String[] args){if(!MlgPhysics.window(69,0)||MlgPhysics.window(69,.42))throw new AssertionError("69-block walk-only clutch window");if(!MlgPhysics.choice(26,.42).equals("Оба"))throw new AssertionError("26-block both cases");if(MlgPhysics.window(Double.NaN,0)||MlgPhysics.window(0,0)||MlgPhysics.window(513,0))throw new AssertionError("Invalid height");boolean jumpOnly=false,neither=false;for(int height=1;height<256;height++){String actual=MlgPhysics.choice(height,.42);if(actual.equals("Прыгнуть"))jumpOnly=true;if(actual.equals("Нет окна"))neither=true;}if(!jumpOnly||!neither)throw new AssertionError("All discrete outcomes must occur");System.out.println("MLG_PHYSICS_PASS");}
}
