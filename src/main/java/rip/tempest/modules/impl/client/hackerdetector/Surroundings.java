package rip.tempest.modules.impl.client.hackerdetector;

public interface Surroundings {
    boolean standing(double x, double y, double z);

    boolean obstructed(double x, double y, double z);

    boolean air(double x, double y, double z);

    boolean fastFloor(double x, double y, double z);
}
