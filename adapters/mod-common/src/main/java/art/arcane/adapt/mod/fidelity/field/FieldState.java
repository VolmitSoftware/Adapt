package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;

import java.util.Base64;
import java.util.Objects;

/** What a field entity shows, synced to clients as one string. */
public record FieldState(FieldSpec.Shape shape, double radius, double height, FxArgs args) {
    public static final FieldState NONE = new FieldState(FieldSpec.Shape.DOME, 0.0D, 0.0D, FxArgs.EMPTY);
    /** Argument naming the network id of the entity an attached field follows. */
    public static final String HOST = "host";

    public FieldState {
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(args, "args");
    }

    public String encode() {
        return shape.name() + '|' + radius + '|' + height + '|' + Base64.getEncoder().encodeToString(args.encode());
    }

    /** The decoded state, or {@link #NONE} for an empty or broken string. */
    public static FieldState decode(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return NONE;
        }
        String[] parts = encoded.split("\\|", 4);
        if (parts.length != 4) {
            return NONE;
        }
        try {
            FieldSpec.Shape shape = FieldSpec.Shape.valueOf(parts[0]);
            double radius = Double.parseDouble(parts[1]);
            double height = Double.parseDouble(parts[2]);
            FxArgs args = parts[3].isEmpty() ? FxArgs.EMPTY : FxArgs.decode(Base64.getDecoder().decode(parts[3]));
            return new FieldState(shape, radius, height, args);
        } catch (IllegalArgumentException broken) {
            return NONE;
        }
    }
}
