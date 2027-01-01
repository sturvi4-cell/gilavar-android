package az.gilavar.app;

/** Три уровня картинки. Замер проходит по всем трем и показывает, сколько телефон успевает. */
enum Quality {
    LIGHT("Экономно", 0.45f, false, false, false, 0.5f, 0.75f),
    NORMAL("Обычно", 0.6f, true, true, false, 0.6f, 1f),
    FULL("Красиво", 0.75f, true, true, true, 1f, 1f);

    final String title;
    /** Размер отражения в зеркале относительно экрана. */
    final float mirror;
    final boolean msaa, occlusion, depthOfField;
    /** Границы, в которых движок сам меняет разрешение, чтобы успевать. */
    final float minScale, maxScale;

    Quality(String title, float mirror, boolean msaa, boolean occlusion, boolean depthOfField, float minScale, float maxScale) {
        this.title = title;
        this.mirror = mirror;
        this.msaa = msaa;
        this.occlusion = occlusion;
        this.depthOfField = depthOfField;
        this.minScale = minScale;
        this.maxScale = maxScale;
    }
}
