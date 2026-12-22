package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Herbalism, second ability: an arrow of yours that hits your own pet, golem or a friend does no damage
 * and spends a crop from your pack to heal them instead.
 */
public final class PoulticeShot extends PairAbility<PoulticeShot.Config> {
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Long> lastPoultice = new ConcurrentHashMap<>();
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public PoulticeShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    lastPoultice.clear();
    windows.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healScaleByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().regenTicksByLevel, level) * TICK_MILLIS, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 3);
    statLore(v, Format.duration(getConfig().perTargetMillis, 0), 4);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || !friendly(player, target)) {
      return;
    }
    e.setCancelled(true);
    // An owned pet is never a kill-reward target. It can still receive care at the cost of a crop.
    // Reject farmed origins even when the owner is the one tending the animal.
    boolean pet = TamePets.isOwnedPet(target, player.uuid());
    fire(player, pet ? null : target, target.location(), pet && MobOrigin.isFarmed(getSkill(), target), e);
  }

  /** Your own pet or golem, a teammate, or a player you may not hurt here. */
  private boolean friendly(PlayerRef player, LivingRef target) {
    if (TamePets.isOwnedPet(target, player.uuid()) || OwnedGolems.ownedBy(target, player.uuid())) {
      return true;
    }
    return target instanceof PlayerRef other && !other.uuid().equals(player.uuid())
        && (player.isOnTeamWith(other) || !canDamageTarget(player, other));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null || !(hit.damager() instanceof ProjectileRef arrow) || !(hit.entity() instanceof LivingRef target)
        || !target.isValid() || target.isDead() || !friendly(player, target)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    Long last = lastPoultice.get(target.uuid());
    if (last != null && (now - last) * TICK_MILLIS < getConfig().perTargetMillis) {
      return Outcome.MISSED;
    }
    double missing = target.maxHealth() - target.health();
    Window window = windows.get(target.uuid());
    boolean fresh = window == null || (now - window.start()) * TICK_MILLIS >= getConfig().windowMillis;
    double room = byLevel(getConfig().capByLevel, use.level()) - (fresh ? 0D : window.healed());
    Id crop = firstCrop(player.inventory());
    if (crop == null || missing <= 0D || room <= 0D) {
      return Outcome.MISSED;
    }
    IronStomach stomach = owned(IronStomach.ID, IronStomach.class);
    int stomachLevel = stomach == null ? 0 : stomach.getActiveLevel(player);
    double extra = stomachLevel > 0 ? HerbalismHungryHippo.saturationBonus(stomachLevel, crop)
        : HerbalismHungryHippo.saturationBonus(player, crop);
    double medicine = getConfig().foods.get(crop.toString()) * (getConfig().doubled.contains(crop.toString()) ? 2D : 1D)
        * byLevel(getConfig().healScaleByLevel, use.level()) + extra;
    double amount = Math.min(medicine, Math.min(missing, room));
    if (!Double.isFinite(amount) || amount <= 0D || player.inventory().removeItem(crop, 1) < 1) {
      return Outcome.MISSED;
    }
    lastPoultice.put(target.uuid(), now);
    if (ArrowShots.movable(arrow)) {
      arrow.remove();
    }
    double healed = target.regainHealth(amount, EntityRegainHealthEvent.Reason.MAGIC);
    prune(now);
    if (!Double.isFinite(healed) || healed <= 0D) {
      return Outcome.MISSED;
    }
    windows.put(target.uuid(), new Window(fresh ? now : window.start(), (fresh ? 0D : window.healed()) + healed));
    target.addEffect(EffectInstance.of(REGENERATION, byLevel(getConfig().regenTicksByLevel, use.level()), 0));
    addStat(player, "ranged.poultice-shot.healed", (int) Math.round(healed));
    cue(target.location(), new FxCue(RangedPairCues.POULTICE_SHOT, FxArgs.builder().number("height", target.height())
            .number("healed", healed).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.ring(Particles.COMPOSTER, 0.5D, 8, 0.1D).sound(Sounds.ENTITY_GENERIC_EAT, 0.8F, 1.1F));
    return Outcome.QUIET;
  }

  /** The crop in the first pack slot that holds one. */
  private @Nullable Id firstCrop(InventoryRef pack) {
    for (ItemRef item : pack.contents()) {
      if (item != null && !item.isEmpty() && getConfig().foods.containsKey(item.type().toString())) {
        return item.type();
      }
    }
    return null;
  }

  private void prune(long now) {
    if (lastPoultice.size() > getConfig().trackedTargetLimit) {
      lastPoultice.values().removeIf((Long tick) -> (now - tick) * TICK_MILLIS > getConfig().perTargetMillis);
    }
    if (windows.size() > getConfig().trackedTargetLimit) {
      windows.values().removeIf((Window window) -> (now - window.start()) * TICK_MILLIS > getConfig().windowMillis);
    }
  }

  private record Window(long start, double healed) {
  }

  @ConfigDescription("Arrows that hit your pets, golems or friends spend a crop from your pack and heal them instead of hurting them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Crops that work as medicine, with the health each heals before the level scale.", impact = "Adding crops lets more foods heal; higher numbers heal more.")
    Map<String, Integer> foods = new LinkedHashMap<>(Map.of("minecraft:wheat", 1, "minecraft:carrot", 3, "minecraft:potato", 1,
        "minecraft:beetroot", 1, "minecraft:melon_slice", 2, "minecraft:sweet_berries", 2, "minecraft:glow_berries", 2,
        "minecraft:golden_carrot", 6, "minecraft:glistering_melon_slice", 2));
    @ConfigDoc(value = "Crops that heal double.", impact = "Adding crops makes them heal twice as much.")
    List<String> doubled = new ArrayList<>(List.of("minecraft:golden_carrot", "minecraft:glistering_melon_slice"));
    @ConfigDoc(value = "Share of a crop's health that heals at levels 1, 2 and 3.", impact = "Higher values heal more per crop.")
    double[] healScaleByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Ticks of Regeneration I the target gets at levels 1, 2 and 3.", impact = "Higher values keep the target mending longer.")
    int[] regenTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Most health one target can be healed in a minute at levels 1, 2 and 3.", impact = "Higher values let one target be mended through longer fights.")
    double[] capByLevel = {20D, 30D, 40D};
    @ConfigDoc(value = "Milliseconds before the same target can be mended again.", impact = "Lower values let you mend one target more often.")
    long perTargetMillis = 3_000L;
    @ConfigDoc(value = "Milliseconds the per-target health cap covers.", impact = "Higher values stretch the cap over a longer fight.")
    long windowMillis = 60_000L;
    @ConfigDoc(value = "Targets tracked before expired timers are swept.", impact = "Higher values keep more history before cleanup.")
    int trackedTargetLimit = 256;
  }
}
