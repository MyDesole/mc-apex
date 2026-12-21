package ru.mcapex.rift;
import org.bukkit.util.Vector;
final class CombatKnockback {
    static Vector velocity(Vector previous,Vector direction,double strength,boolean brute){
        Vector flat=direction.clone().setY(0);
        if(flat.lengthSquared()<0.0001)return previous.clone();
        flat.normalize();double horizontal=Math.max(0.4,strength);
        Vector next=new Vector(previous.getX()*0.5+flat.getX()*horizontal,
            Math.min(0.4,previous.getY()*0.5+0.4),previous.getZ()*0.5+flat.getZ()*horizontal);
        return brute?resist(next):next;
    }
    static Vector resist(Vector velocity){return new Vector(velocity.getX()*0.55,velocity.getY()*0.8,velocity.getZ()*0.55);}
    private CombatKnockback(){}
}
