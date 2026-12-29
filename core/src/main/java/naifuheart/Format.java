package naifuheart;

/** Texture formats. The first three are block compressed. */
public enum Format {
    BC1(8), BC5(16), BC7(16), RG8(2), RGBA8(4), DEPTH(4);

    /** Bytes per block of 4x4 pixels, or per pixel. */
    public final int size;

    Format(int size) { this.size = size; }

    static Format of(int dxgi) {
        return switch (dxgi) {
            case 28 -> RGBA8;
            case 49 -> RG8;
            case 71 -> BC1;
            case 83 -> BC5;
            case 98 -> BC7;
            default -> throw new IllegalArgumentException("Model file is damaged: format " + dxgi);
        };
    }

    public boolean blocks() { return ordinal() < 3; }
    int bytes(int width, int height) { return width * height * size / (blocks() ? 16 : 1); }
}
