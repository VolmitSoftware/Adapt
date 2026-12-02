package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Brewing, first ability: an unseen melee hit uses one harmful potion from your off hand on the target,
 * at a longer duration. Poison, Weakness, Slowness and the Bottled brews all work.
 */
public final class CoatedAmbush extends PairAbility<CoatedAmbush.Config> {
  private static final Set<String> POTIONS = Set.of("potion", "splash_potion", "lingering_potion");
  private static final Rgb TOXIN = new Rgb(78, 154, 46);
  private static final long CHECK_MILLIS = 500L;
  private final Map<UUID, FxAttach> drips = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextCheck = new ConcurrentHashMap<>();

  public CoatedAmbush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().durationScaleByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = System.currentTimeMillis();
    Long next = nextCheck.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextCheck.put(player.uuid(), now + CHECK_MILLIS);
    drip(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextCheck.remove(e.player().uuid());
    FxAttach drip = drips.remove(e.player().uuid());
    if (drip != null) {
      drip.end();
    }
  }

  @Override
  public void unregister() {
    for (FxAttach drip : drips.values()) {
      drip.end();
    }
    drips.clear();
    nextCheck.clear();
    super.unregister();
  }

  /** Keeps a drip in the coating's colour on the weapon while a harmful potion sits in the off hand. */
  private void drip(PlayerRef player) {
    ItemRef potion = player.inventory().offHand();
    boolean coated = getActiveLevel(player) > 0 && POTIONS.contains(potion.type().path())
        && !harmful(potion, 1D).isEmpty();
    FxAttach shown = drips.get(player.uuid());
    if (!coated) {
      if (shown != null) {
        shown.end();
        drips.remove(player.uuid());
      }
      return;
    }
    FxArgs args = FxArgs.builder().color("tint", tint(potion)).build();
    if (shown != null && shown.active()) {
      shown.update(args);
      return;
    }
    FxAttach started = Fx.attach(this, player, new FxCue(StealthDeclarations.cue("coated_drip"), args),
        FxKind.AESTHETIC, player);
    if (started.active()) {
      drips.put(player.uuid(), started);
    }
  }

  private static Rgb tint(ItemRef potion) {
    PotionContents contents = potion.potionContents().orElse(null);
    return contents == null || contents.color() == null ? TOXIN : contents.color();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !POTIONS.contains(combat.attacker().inventory().offHand().type().path())
        || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef potion = inventory.offHand();
    List<EffectInstance> harmful = target == null ? List.of() : harmful(potion, byLevel(getConfig().durationScaleByLevel, use.level()));
    if (harmful.isEmpty()) {
      return Outcome.MISSED;
    }
    for (EffectInstance effect : harmful) {
      target.addEffect(effect);
    }
    Rgb tint = tint(potion);
    if (potion.amount() <= 1) {
      inventory.setOffHand("potion".equals(potion.type().path())
          ? AdaptApi.platform().host().items().create(Id.minecraft("glass_bottle"))
          : AdaptApi.platform().host().items().empty());
    } else {
      potion.setAmount(potion.amount() - 1);
      inventory.setOffHand(potion);
    }
    cue(target.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("coated"),
            FxArgs.builder().color("tint", tint).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.WITCH, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private static List<EffectInstance> harmful(ItemRef potion, double scale) {
    PotionContents contents = potion.potionContents().orElse(null);
    List<EffectInstance> effects = new ArrayList<>();
    if (contents == null) {
      return effects;
    }
    List<EffectInstance> all = new ArrayList<>(contents.customEffects());
    if (contents.potion() != null) {
      all.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
    }
    for (EffectInstance effect : all) {
      if (AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.HARMFUL) {
        int ticks = effect.isInfinite() ? 200 : Math.max(20, (int) Math.round(effect.durationTicks() * scale));
        effects.add(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      }
    }
    return effects;
  }

  @ConfigDescription("An unseen hit coats the target with a harmful potion from your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times the potion's duration the target gets at levels 1, 2 and 3.", impact = "Higher values keep the effect on longer.")
    double[] durationScaleByLevel = {1.5D, 2D, 3D};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
