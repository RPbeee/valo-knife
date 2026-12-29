package naifuheart;

/** How a section is drawn at one moment. */
final class Look {
    float reach = 2;            // how far the form extends from the grip, 0..1; above 1.5 it is whole
    float glow, alpha = 1;
    float lit, gone;            // cards: inner light and progress of their fading, 0..1
    float ragged = .3f;         // unevenness of the edge of `reach`
    boolean breaking;
    float since = 1000;         // frames since it appeared within the clip
}
