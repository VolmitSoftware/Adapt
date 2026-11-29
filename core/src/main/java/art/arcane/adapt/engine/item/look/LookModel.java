package art.arcane.adapt.engine.item.look;

/** How an item look's 16x16 texture is held and shown: the parent model its generated model takes. */
public enum LookModel {
  /** A flat item, held like paper. */
  GENERATED("minecraft:item/generated"),
  /** A tool, held at an angle like a stick. */
  HANDHELD("minecraft:item/handheld");

  private final String parent;

  LookModel(String parent) {
    this.parent = parent;
  }

  public String parent() {
    return parent;
  }

  /** The model named {@code name} in a look file ({@code generated} or {@code handheld}), case-insensitive. */
  public static LookModel named(String name) {
    for (LookModel model : values()) {
      if (model.name().equalsIgnoreCase(name)) {
        return model;
      }
    }
    throw new IllegalArgumentException("Unknown item look model '" + name + "'");
  }
}
