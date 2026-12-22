package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;

/**
 * Potions bound to their brewer because they carry an effect stronger than any stand brews. Only the brewer and the
 * brewer's pets keep the extra level; anyone else drinking, splashed or standing in the cloud gets the strongest level
 * a stand makes. The potion's drink, splash or cloud round opens a source for its tick on the applying thread, and
 * the effects that follow are clamped through {@link #clamp}.
 */
public final class BrewerBoundPotions {
  private static final DataKey<String> BOUND = DataKey.adapt("brewer_bound", DataCodecs.STRING);
  private static final Set<EntityPotionEffectEvent.Cause> POTION_CAUSES = Set.of(EntityPotionEffectEvent.Cause.POTION_DRINK,
      EntityPotionEffectEvent.Cause.POTION_SPLASH, EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD);
  private static final ThreadLocal<Source> SOURCE = new ThreadLocal<>();

  private BrewerBoundPotions() {
  }

  private record Source(UUID brewer, long tick) {
  }

  /** Binds {@code potion}'s over-strength effects to {@code brewer}. */
  public static void bind(ItemRef potion, UUID brewer) {
    potion.data().set(BOUND, brewer.toString());
  }

  /** The brewer {@code potion} is bound to, or null. */
  public static @Nullable UUID boundTo(@Nullable ItemRef potion) {
    return potion == null || potion.isEmpty() ? null : parse(potion.data().get(BOUND));
  }

  /**
   * Lowers an effect a bound potion is giving someone other than its brewer or the brewer's pets to the strongest
   * level a stand brews: the change is cancelled and given again at that level.
   */
  public static void clamp(EntityPotionEffectEvent e) {
    Source source = SOURCE.get();
    EffectInstance effect = e.newEffect();
    if (e.isCancelled() || source == null || effect == null || !POTION_CAUSES.contains(e.cause())
        || source.tick() != AdaptApi.clock().tick()) {
      return;
    }
    LivingRef target = e.entity();
    if (target.uuid().equals(source.brewer()) || source.brewer().equals(target.tameOwner())) {
      return;
    }
    int cap = Math.max(0, BrewingBrews.maxBrewedLevel(effect.type()));
    if (effect.amplifier() <= cap) {
      return;
    }
    e.setCancelled(true);
    target.addEffect(EffectInstance.of(effect.type(), effect.durationTicks(), cap).withAmbient(effect.ambient())
        .withParticles(effect.particles()).withIcon(effect.icon()));
  }

  static void open(@Nullable UUID brewer) {
    if (brewer == null) {
      SOURCE.remove();
    } else {
      SOURCE.set(new Source(brewer, AdaptApi.clock().tick()));
    }
  }

  private static @Nullable UUID cloudBound(@Nullable EntityRef cloud) {
    return cloud == null ? null : parse(cloud.data().get(BOUND));
  }

  private static @Nullable UUID parse(@Nullable String value) {
    if (value == null || value.isEmpty()) {
      return null;
    }
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  /** Opens a source for each bound drink, splash and cloud round and clamps what follows; registered once. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerItemConsumeEvent e) {
      open(e.isCancelled() ? null : boundTo(e.item()));
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PotionSplashEvent e) {
      open(e.isCancelled() ? null : boundTo(e.item()));
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(LingeringPotionSplashEvent e) {
      UUID brewer = boundTo(e.item());
      if (!e.isCancelled() && brewer != null) {
        e.cloud().data().set(BOUND, brewer.toString());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(AreaEffectCloudApplyEvent e) {
      open(e.isCancelled() ? null : cloudBound(e.cloud()));
    }

    @Handle(priority = EventPriority.HIGH)
    public void on(EntityPotionEffectEvent e) {
      clamp(e);
    }
  }
}
