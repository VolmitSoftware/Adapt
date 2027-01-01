package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Brewing, first ability: sneak and right-click with a sword while a harmful potion is in the off hand to
 * coat the blade. The coat belongs to the player who put it on and lands the potion's harmful effects on each of their
 * sword hits for a number of hits.
 */
public final class CoatedEdge extends PairAbility<CoatedEdge.Config> {
  /** The coat on a sword: who put it on, how many hits it has left and the harmful effects it carries. */
  record Coat(UUID owner, int hitsLeft, List<EffectInstance> effects) {
  }

  static final DataKey<Coat> COAT = DataKey.adapt("blade_coat", DataCodecs.map(DataCodecs.STRING, CoatedEdge::encode, CoatedEdge::decode));
  private static final Rgb FALLBACK_COLOR = Rgb.of(0x7B3FA0);
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");
  private static final Id LINGERING_POTION = Id.minecraft("lingering_potion");
  private static final int LAYER_TICKS = 1200;
  private static final int PRUNE_AT = 256;

  private final Map<UUID, Long> creatureGate = new ConcurrentHashMap<>();
  private final Map<UUID, Long> instants = new ConcurrentHashMap<>();
  private final Map<UUID, Map<Id, Long>> playerGate = new ConcurrentHashMap<>();

  public CoatedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hitsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().secondsByLevel, level), 0) + " s", 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || getActiveLevel(player) <= 0 || !ItemKinds.isSword(player.inventory().mainHand())
        || coatingEffects(player.inventory().offHand()).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef potion = player.inventory().offHand();
    ItemRef sword = player.inventory().mainHand();
    List<EffectInstance> effects = coatingEffects(potion);
    if (effects.isEmpty() || !ItemKinds.isSword(sword)) {
      return Outcome.MISSED;
    }
    int hits = byLevel(getConfig().hitsByLevel, use.level());
    sword.data().set(COAT, new Coat(player.uuid(), hits, effects));
    player.inventory().setMainHand(sword);
    useUp(player, potion);
    Rgb color = color(effects);
    FidelityKit.layer(player, SwordsDeclarations.LAYER_BLADE_COAT, color, hits, LAYER_TICKS);
    cue(player.location(), coatCue(color, false), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.WITCH, 6, 0.2D, 0.3D, 0.2D, 0.05D, 0D));
    return Outcome.QUIET;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.blockedDamage() > 0D) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef attacker = combat.attacker();
    ItemRef sword = attacker.inventory().mainHand();
    Coat coat = sword.data().get(COAT);
    int level = getActiveLevel(attacker);
    if (coat == null || level <= 0 || !coat.owner().equals(attacker.uuid()) || coat.hitsLeft() <= 0) {
      return;
    }
    LivingRef target = combat.target();
    if (!land(attacker, target, coat, level)) {
      return;
    }
    int left = coat.hitsLeft() - 1;
    if (left <= 0) {
      sword.data().remove(COAT.id());
      FidelityKit.hide(attacker, SwordsDeclarations.LAYER_BLADE_COAT);
    } else {
      sword.data().set(COAT, new Coat(coat.owner(), left, coat.effects()));
      FidelityKit.layer(attacker, SwordsDeclarations.LAYER_BLADE_COAT, color(coat.effects()), left, LAYER_TICKS);
    }
    attacker.inventory().setMainHand(sword);
    Rgb color = color(coat.effects());
    cue(target.location().add(0D, 1D, 0D), coatCue(color, true), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter emitter) -> emitter.particle(Particles.WITCH, 3, 0.2D, 0.3D, 0.2D, 0.02D, 0D));
  }

  /** Lands what the gates let through; true when anything landed, so the hit spends a charge. */
  private boolean land(PlayerRef attacker, LivingRef target, Coat coat, int level) {
    long now = System.currentTimeMillis();
    prune(now);
    boolean toPlayer = target instanceof PlayerRef;
    if (!toPlayer && now - creatureGate.getOrDefault(target.uuid(), 0L) < getConfig().perTargetMillis) {
      return false;
    }
    double seconds = byLevel(getConfig().secondsByLevel, level) * BrewingLingering.durationMultiplier(attacker);
    boolean landed = false;
    for (EffectInstance effect : coat.effects()) {
      if (toPlayer && !playerMayGet(target.uuid(), effect.type(), now)) {
        continue;
      }
      if (Brews.instant(effect.type())) {
        landed |= harm(attacker, target, effect, now, toPlayer);
        continue;
      }
      int ticks = (int) Math.round(seconds * 20D * (toPlayer ? getConfig().playerDurationFactor : 1D));
      landed |= ticks > 0 && target.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
    }
    if (landed && !toPlayer) {
      creatureGate.put(target.uuid(), now);
    }
    return landed;
  }

  private boolean harm(PlayerRef attacker, LivingRef target, EffectInstance effect, long now, boolean toPlayer) {
    if (!toPlayer && now - instants.getOrDefault(target.uuid(), 0L) < getConfig().instantMillis) {
      return false;
    }
    instants.put(target.uuid(), now);
    double damage = getConfig().instantDamage * Math.pow(2D, effect.amplifier());
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, attacker));
    return true;
  }

  /** Whether the per-player gate and the exclusion list let {@code effect} land on a player now; opens the gate when it does. */
  private boolean playerMayGet(UUID target, Id effect, long now) {
    if (getConfig().playerExcluded.contains(effect.path())) {
      return false;
    }
    Map<Id, Long> gates = playerGate.computeIfAbsent(target, (UUID ignored) -> new ConcurrentHashMap<>());
    Long last = gates.get(effect);
    if (last != null && now - last < getConfig().perPlayerEffectMillis) {
      return false;
    }
    gates.put(effect, now);
    return true;
  }

  private void prune(long now) {
    if (creatureGate.size() > PRUNE_AT) {
      creatureGate.values().removeIf((Long at) -> now - at > getConfig().perTargetMillis);
    }
    if (instants.size() > PRUNE_AT) {
      instants.values().removeIf((Long at) -> now - at > getConfig().instantMillis);
    }
    if (playerGate.size() > PRUNE_AT) {
      playerGate.values().removeIf((Map<Id, Long> gates) -> {
        gates.values().removeIf((Long at) -> now - at > getConfig().perPlayerEffectMillis);
        return gates.isEmpty();
      });
    }
  }

  /** The potion goes; its bottle comes back to the inventory, or to the ground when the inventory is full. */
  private static void useUp(PlayerRef player, ItemRef potion) {
    ItemRef rest = potion.copyWithAmount(Math.max(0, potion.amount() - 1));
    player.inventory().setOffHand(rest.amount() <= 0 ? AdaptApi.platform().host().items().empty() : rest);
    ItemRef bottle = AdaptApi.platform().host().items().create(GLASS_BOTTLE);
    for (ItemRef left : player.inventory().addItem(bottle)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  /** The harmful effects of a drinkable, splash or lingering potion, instant ones included; empty for anything else. */
  private static List<EffectInstance> coatingEffects(@Nullable ItemRef potion) {
    if (potion == null || potion.isEmpty() || !(POTION.equals(potion.type()) || SPLASH_POTION.equals(potion.type())
        || LINGERING_POTION.equals(potion.type()))) {
      return List.of();
    }
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(potion)) {
      if (Brews.harmful(effect.type()) && !effect.isInfinite()) {
        harmful.add(effect);
      }
    }
    return harmful;
  }

  private static Rgb color(List<EffectInstance> effects) {
    return effects.isEmpty() ? FALLBACK_COLOR : BrewFx.color(effects);
  }

  private static FxCue coatCue(Rgb color, boolean hit) {
    return new FxCue(SwordsPairCues.COATED_EDGE, FxArgs.builder().color("color", color).flag("hit", hit).build());
  }

  private static String encode(Coat coat) {
    List<String> parts = new ArrayList<>();
    for (EffectInstance effect : coat.effects()) {
      parts.add(effect.type() + "," + effect.amplifier());
    }
    return coat.owner() + ";" + coat.hitsLeft() + ";" + String.join("|", parts);
  }

  private static @Nullable Coat decode(String stored) {
    try {
      String[] fields = stored.split(";", 3);
      List<EffectInstance> effects = new ArrayList<>();
      for (String part : fields[2].split("\\|")) {
        String[] pair = part.split(",");
        effects.add(EffectInstance.of(Id.parse(pair[0]), 1, Integer.parseInt(pair[1])));
      }
      return new Coat(UUID.fromString(fields[0]), Integer.parseInt(fields[1]), List.copyOf(effects));
    } catch (RuntimeException malformed) {
      return null;
    }
  }

  @ConfigDescription("Sneak and right-click with a sword over a harmful off-hand potion to coat the blade; its hits land the potion's effects.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword hits one coat lasts at levels 1, 2 and 3.", impact = "Higher values keep the coat on for more of a fight.")
    int[] hitsByLevel = {30, 45, 60};
    @ConfigDoc(value = "Seconds each coated hit gives a creature the potion's effects at levels 1, 2 and 3.", impact = "Higher values make each application last longer.")
    double[] secondsByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Milliseconds before the same creature takes the coat again.", impact = "Higher values apply the coat less often to one creature.")
    long perTargetMillis = 2_000L;
    @ConfigDoc(value = "Milliseconds before the same player takes the same coated effect again.", impact = "Higher values leave players clear for longer between applications.")
    long perPlayerEffectMillis = 8_000L;
    @ConfigDoc(value = "Share of the application length a player gets.", impact = "Lower values shorten every coated effect on players.")
    double playerDurationFactor = 0.5D;
    @ConfigDoc(value = "Effects that never land on a player, by name.", impact = "Adding a name keeps that effect off players.")
    List<String> playerExcluded = new ArrayList<>(List.of("blindness", "darkness", "nausea"));
    @ConfigDoc(value = "Base damage of an instant harming coat before its level doubles it.", impact = "Higher values make instant harming hit harder.")
    double instantDamage = 6D;
    @ConfigDoc(value = "Milliseconds between instant harming hits on one creature.", impact = "Higher values space instant damage further apart.")
    long instantMillis = 3_000L;
  }
}
