package me.asumji.util;

import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;

public class Rendering {
    public static void renderWaypoint(AABB box, Color color) {
        Gizmos.cuboid(box, GizmoStyle.fill(ARGB.color(color.getAlpha(), color.getRed(), color.getGreen(), color.getBlue())));
    }

    public static void renderLine(float width, Vec3 p1, Vec3 p2, Color color) {
        Gizmos.line(p1, p2, ARGB.color(color.getAlpha(), color.getRed(), color.getGreen(), color.getBlue()), width);
    }

    public static void renderDisk(Vec3 center, double innerRadius, double outerRadius, int slices, Color color) {
        GizmoStyle style = GizmoStyle.fill(ARGB.color(color.getAlpha(), color.getRed(), color.getGreen(), color.getBlue()));
        for (int i = 0; i < slices; i++) {
            double angle = 2 * Math.PI * i / slices;
            double nextAngle = 2 * Math.PI * (i + 1) / slices;
            Vec3 direction = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 nextDirection = new Vec3(Math.cos(nextAngle), 0, Math.sin(nextAngle));
            //Has to be wound this way for the top side to be visible
            Gizmos.rect(center.add(direction.scale(innerRadius)), center.add(nextDirection.scale(innerRadius)), center.add(nextDirection.scale(outerRadius)), center.add(direction.scale(outerRadius)), style);
        }
    }
}