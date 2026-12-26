package downloadrouter.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.stream.IntStream;

/** 창과 트레이에 쓰는 아이콘. 크기마다 새로 그려 작은 크기에서도 또렷하다. */
final class AppIcon {

    enum Look {
        ACTIVE(new Color(0x2F8CFF), new Color(0x1565D8)),
        PAUSED(new Color(0x8A8F98), new Color(0x646A73)),
        PROBLEM(new Color(0xF0A030), new Color(0xD07A10));

        private final Color top;
        private final Color bottom;

        Look(Color top, Color bottom) {
            this.top = top;
            this.bottom = bottom;
        }
    }

    private AppIcon() {
    }

    static List<Image> windowIcons() {
        return sizes(Look.ACTIVE);
    }

    /** 화면 배율에 맞는 크기를 골라 쓰게 여러 크기를 한 그림으로 묶는다. */
    static Image trayIcon(Look look) {
        return new BaseMultiResolutionImage(sizes(look).toArray(Image[]::new));
    }

    private static List<Image> sizes(Look look) {
        return IntStream.of(16, 20, 24, 32, 40, 48, 64).<Image>mapToObj(size -> paint(size, look)).toList();
    }

    /** 위에서 내려온 것이 두 갈래로 나뉘어 내려가는 모양. */
    static BufferedImage paint(int size, Look look) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(size / 16.0, size / 16.0);

        g.setPaint(new GradientPaint(0, 0, look.top, 0, 16, look.bottom));
        g.fill(new RoundRectangle2D.Double(0.5, 0.5, 15, 15, 5, 5));

        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (look == Look.PAUSED) {
            g.draw(new Line2D.Double(6, 5, 6, 11));
            g.draw(new Line2D.Double(10, 5, 10, 11));
        } else {
            g.draw(new Line2D.Double(8, 3.2, 8, 5));
            for (int side : new int[]{-1, 1}) {
                double x = 8 + side * 3.5;
                Path2D branch = new Path2D.Double();
                branch.moveTo(8, 5);
                branch.curveTo(8, 7.6, x, 6.6, x, 9.4);
                branch.lineTo(x, 12.6);
                g.draw(branch);

                Path2D arrowHead = new Path2D.Double();
                arrowHead.moveTo(x - 1.9, 10.7);
                arrowHead.lineTo(x, 12.6);
                arrowHead.lineTo(x + 1.9, 10.7);
                g.draw(arrowHead);
            }
        }
        g.dispose();
        return image;
    }
}
