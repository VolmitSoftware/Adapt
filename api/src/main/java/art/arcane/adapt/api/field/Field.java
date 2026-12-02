package art.arcane.adapt.api.field;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Collection;

/** An open area effect. */
@ApiStatus.Experimental
public interface Field {
  Loc center();

  double radius();

  boolean active();

  Collection<EntityRef> inside();

  void resize(double radius);

  /** New parameters for the field's renderer, such as a fill level or a factor. */
  void update(FxArgs args);

  void close();
}
