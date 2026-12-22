package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Swords, first ability: blocks you throw with Brickbat bleed what they hit, as Bloody Blade does,
 * and a thrown glass block shatters and bleeds every creature near it too.
 */
public final class SharpMasonry extends PairAbility<SharpMasonry.Config> {
  private static final Id SHARD = Id.minecraft("glass_pane");

  public SharpMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass"));
    BrickbatHits.onModded(Id.adapt("architect/sharp_masonry"), this::seen);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().bleedMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().shatterRadiusByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && getActiveLevel(hit.thrower()) > 0 && (hit.target() != null || isGlass(hit.block()))) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrickbatHits.Throw hit = context(BrickbatHits.Throw.class);
    PlayerRef player = use.player();
    if (hit == null) {
      return Outcome.MISSED;
    }
    long bleed = byLevel(getConfig().bleedMillisByLevel, use.level());
    int bled = 0;
    if (hit.target() != null && canDamageTarget(player, hit.target())) {
      Bleeds.start(this, player, hit.target(), bleed, getConfig().damagePerProc);
      bled++;
    }
    if (isGlass(hit.block())) {
      double radius = byLevel(getConfig().shatterRadiusByLevel, use.level());
      for (EntityRef entity : hit.impact().world().entitiesIn(Box.around(hit.impact().position(), radius, radius, radius),
          (EntityRef candidate) -> candidate instanceof LivingRef && candidate.has(EntityTrait.ENEMY))) {
        LivingRef mob = (LivingRef) entity;
        if ((hit.target() == null || !mob.uuid().equals(hit.target().uuid())) && canDamageTarget(player, mob)) {
          if (!Shards.fly(player, hit.impact(), mob, SHARD, (LivingRef struck) -> {
            if (canDamageTarget(player, struck)) {
              Bleeds.start(this, player, struck, bleed, getConfig().damagePerProc);
            }
          })) {
            Bleeds.start(this, player, mob, bleed, getConfig().damagePerProc);
          }
          bled++;
        }
      }
    }
    return bled > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean isGlass(Id type) {
    return type.path().contains("glass");
  }

  @ConfigDescription("Thrown blocks bleed what they hit, and thrown glass bleeds everything near where it shatters.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the bleed lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values bleed longer.")
    long[] bleedMillisByLevel = {2000L, 3500L, 5000L};
    @ConfigDoc(value = "How far glass shatters at levels 1, 2 and 3, in blocks.", impact = "Higher values bleed more of a crowd.")
    double[] shatterRadiusByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Damage each half second of bleeding.", impact = "Higher values make bleeds hurt more.")
    double damagePerProc = 0.5D;
  }
}
