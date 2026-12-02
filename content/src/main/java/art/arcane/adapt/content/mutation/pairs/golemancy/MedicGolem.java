package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Golemancy leading Brewing, second ability: a Guardian golem with splash potions in its home chest throws healing at
 * you when you drop low and harmful brews at what it is fighting.
 */
public final class MedicGolem extends PairAbility<MedicGolem.Config> {
  private static final Id TOSS_GLASS = Id.minecraft("pink_stained_glass");
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id HARM = Id.minecraft("magic");
  private static final Map<String, Id> HARMFUL = Map.of("poison", Id.minecraft("poison"), "slowness", Id.minecraft("slowness"),
      "weakness", Id.minecraft("weakness"));

  public MedicGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0 && !player.isDead()) {
      fire(player, null, player.location(), Mutations.farmed(player, null));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    for (GolemHandle medic : Golems.near(owner, range, (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN))) {
      InventoryRef chest = Golems.homeChest(medic);
      if (chest == null) {
        continue;
      }
      MobRef golem = medic.entity();
      if (owner.health() <= owner.maxHealth() * getConfig().lowHealthShare && throwHealing(owner, golem, chest)) {
        return Outcome.INSTANT;
      }
      LivingRef foe = golem.target();
      if (foe != null && !foe.isDead() && !(foe instanceof PlayerRef) && canPVE(owner, foe)
          && foe.location().sameWorld(golem.location()) && foe.location().distanceSquared(golem.location()) <= range * range
          && throwHarm(owner, golem, foe, chest)) {
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  private boolean throwHealing(PlayerRef owner, MobRef golem, InventoryRef chest) {
    Integer slot = find(chest, (String path) -> path.endsWith("healing") || path.endsWith("regeneration"));
    if (slot == null) {
      return false;
    }
    String path = potion(chest.item(slot));
    take(chest, slot);
    if (path.endsWith("regeneration")) {
      owner.addEffect(EffectInstance.of(Id.minecraft("regeneration"), getConfig().effectTicks, path.startsWith("strong_") ? 1 : 0));
    } else {
      owner.heal(path.startsWith("strong_") ? getConfig().strongHeal : getConfig().heal);
    }
    splash(owner, golem, owner);
    return true;
  }

  private boolean throwHarm(PlayerRef owner, MobRef golem, LivingRef foe, InventoryRef chest) {
    Integer slot = find(chest, (String path) -> path.endsWith("harming") || HARMFUL.containsKey(base(path)));
    if (slot == null) {
      return false;
    }
    String path = potion(chest.item(slot));
    take(chest, slot);
    int amplifier = path.startsWith("strong_") ? 1 : 0;
    if (path.endsWith("harming")) {
      AdaptApi.scheduler().runEntity(foe, () -> foe.damage(amplifier > 0 ? getConfig().strongHarm : getConfig().harm, HARM, golem));
    } else {
      Id effect = HARMFUL.get(base(path));
      AdaptApi.scheduler().runEntity(foe, () -> foe.addEffect(EffectInstance.of(effect, getConfig().effectTicks, amplifier)));
    }
    splash(owner, golem, foe);
    return true;
  }

  private static @Nullable Integer find(InventoryRef chest, Predicate<String> wanted) {
    List<ItemRef> contents = chest.contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item != null && !item.isEmpty() && SPLASH.equals(item.type()) && wanted.test(potion(item))) {
        return slot;
      }
    }
    return null;
  }

  private static String potion(ItemRef item) {
    Optional<PotionContents> contents = item.potionContents();
    Id potion = contents.map(PotionContents::potion).orElse(null);
    return potion == null ? "" : potion.path();
  }

  private static String base(String path) {
    return path.replace("long_", "").replace("strong_", "");
  }

  private static void take(InventoryRef chest, int slot) {
    ItemRef item = chest.item(slot);
    if (item.amount() <= 1) {
      chest.clear(slot);
    } else {
      item.setAmount(item.amount() - 1);
      chest.setItem(slot, item);
    }
  }

  private void splash(PlayerRef owner, MobRef golem, LivingRef at) {
    Vec3 path = at.location().position().subtract(golem.location().position());
    if (Golems.toss(golem, at.location().add(0, 1, 0), AdaptApi.platform().host().items().create(SPLASH_POTION))) {
      golem.swingHand(Hand.MAIN_HAND);
    } else {
      GolemRigs.beam(this, golem.location().add(0, golem.height(), 0), path, TOSS_GLASS, 0.06D, 6, FxKind.AESTHETIC, owner,
          GolemRigs::everyone);
    }
    cue(at.location().add(0, 1, 0), new FxCue(Id.adapt("golemancy/medic"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter emitter) -> emitter.burst(Particles.SPLASH, 12, 0.6D));
  }

  @ConfigDescription("Guardian golems with splash potions in their home chest throw healing at you and harm at their foes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks within which a Guardian throws at levels 1, 2 and 3.", impact = "Higher values let Guardians throw from farther away.")
    double[] rangeByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Share of your maximum health at or below which the Guardian throws healing.", impact = "Higher values heal you sooner.")
    double lowHealthShare = 0.4D;
    @ConfigDoc(value = "Health a splash of Healing gives.", impact = "Higher values heal more per throw.")
    double heal = 4D;
    @ConfigDoc(value = "Health a splash of Healing II gives.", impact = "Higher values heal more per throw.")
    double strongHeal = 8D;
    @ConfigDoc(value = "Damage a splash of Harming deals.", impact = "Higher values hurt more per throw.")
    double harm = 6D;
    @ConfigDoc(value = "Damage a splash of Harming II deals.", impact = "Higher values hurt more per throw.")
    double strongHarm = 12D;
    @ConfigDoc(value = "Ticks a thrown lasting effect such as Poison or Regeneration lasts.", impact = "Higher values make thrown effects last longer.")
    int effectTicks = 400;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
