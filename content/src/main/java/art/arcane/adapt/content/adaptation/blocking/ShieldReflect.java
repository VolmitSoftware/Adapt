package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Shield returns that must not credit anyone with what the returned shot does. */
public final class ShieldReflect {
  private ShieldReflect() {
  }

  /**
   * Removes {@code shot} and launches a copy from {@code from} with {@code velocity} and no shooter, so a kill by it pays
   * no player drops, player XP or skill XP. The copy is marked reflected, so no mirror sends it back again. Run on the
   * thread that owns both the shot and {@code from}. Null when the shot is gone or the copy could not spawn.
   */
  public static @Nullable ProjectileRef launchUnowned(ProjectileRef shot, Loc from, Vec3 velocity) {
    if (!shot.isValid()) {
      return null;
    }
    ProjectileSnapshot copy = shot.snapshot();
    shot.remove();
    return copy.spawn(from, velocity, null, (ProjectileRef launched) -> {
      launched.setShooter(null);
      BlockingMirror.markReflected(launched);
    });
  }
}
