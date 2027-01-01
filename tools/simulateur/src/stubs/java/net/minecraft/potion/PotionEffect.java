package net.minecraft.potion;

public class PotionEffect {
    private final int id;
    private int duration, amplifier;
    public PotionEffect(int id, int duration) { this(id, duration, 0); }
    public PotionEffect(int id, int duration, int amplifier) { this.id = id; this.duration = duration; this.amplifier = amplifier; }
    public int getPotionID() { return id; }
    public int getDuration() { return duration; }
    public int getAmplifier() { return amplifier; }
    public void tick() { duration--; }
    public void combine(PotionEffect o) {
        if (o.amplifier > amplifier) { amplifier = o.amplifier; duration = o.duration; }
        else if (o.amplifier == amplifier && duration < o.duration) duration = o.duration;
    }
}
