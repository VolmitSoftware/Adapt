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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Pickaxe, second ability: below sea level or with no sky above, every sword or Pickblade hit adds a
 * Stone Skin stack and every kill adds more, reaching Resistance II whatever your Stone Skin level.
 */
public final class DeepKill extends PairAbility<DeepKill.Config> {
  private static final Id ARMOR_STAND = Id.minecraft("armor_stand");
  private final Map<UUID, Landed> landed = playerState();

  public DeepKill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
  }

  /** The last creature a counted hit struck, and when. */
  private record Landed(UUID victim, long millis) {
  }

  /** One counted hit. */
  private record Hit() {
  }

  /** One counted kill. */
  private record Kill() {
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
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, String.valueOf(getConfig().hitStacks), 1);
    statLore(v, String.valueOf(byLevel(getConfig().killStacksByLevel, level)), 2);
    statLore(v, String.valueOf(byLevel(getConfig().tierCapByLevel, level)), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || !underground(player)) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || combat.target().type().equals(ARMOR_STAND)) {
      return;
    }
    landed.put(player.uuid(), new Landed(combat.target().uuid(), AdaptApi.clock().millis()));
    fire(player, combat.target(), player.location(), Mutations.farmed(player, combat.target()), new Hit());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || getActiveLevel(killer) <= 0 || !underground(killer) || victim.type().equals(ARMOR_STAND)
        || victim instanceof PlayerRef) {
      return;
    }
    boolean own = e.directDamager() != null && e.directDamager().uuid().equals(killer.uuid());
    if (SwordsKit.swordKiller(e) == null && !(own && struckRecently(killer, victim))) {
      return;
    }
    fire(killer, victim, killer.location(), Mutations.farmed(killer, victim), new Kill());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PickaxeStoneSkin skin = owned(PickaxeStoneSkin.ID, PickaxeStoneSkin.class);
    boolean kill = context(Kill.class) != null;
    if (skin == null || (!kill && context(Hit.class) == null)) {
      return Outcome.MISSED;
    }
    int stacks = kill ? byLevel(getConfig().killStacksByLevel, use.level()) : getConfig().hitStacks;
    skin.add(player, stacks, byLevel(getConfig().tierCapByLevel, use.level()), getConfig().stackLifeMillis);
    int tier = PickaxeStoneSkin.tier(player);
    addStat(player, "swords.deep-kill.stacks", stacks);
    Loc at = player.location().add(0D, 1D, 0D);
    cue(at, new FxCue(SwordsPairCues.DEEP_KILL, FxArgs.builder().integer("tier", tier).integer("stacks", stacks)
        .flag("kill", kill).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter
            .only(player)
            .particle(Particles.POOF, 3 + stacks, 0.35D, 0.5D, 0.35D, 0.01D, 0D)
            .sound(Sounds.BLOCK_STONE_HIT, 0.3F, 0.8F + 0.1F * tier));
    return Outcome.QUIET;
  }

  /** Below sea level, or with no sky light at the head. */
  private boolean underground(PlayerRef player) {
    if (player.location().blockY() < player.world().seaLevel()) {
      return true;
    }
    Loc eye = player.eyeLocation();
    return player.world().blockAt(eye.blockX(), eye.blockY(), eye.blockZ()).skyLight() == 0;
  }

  private boolean struckRecently(PlayerRef killer, LivingRef victim) {
    Landed last = landed.get(killer.uuid());
    return last != null && last.victim().equals(victim.uuid())
        && AdaptApi.clock().millis() - last.millis() <= getConfig().killWindowMillis;
  }

  @ConfigDescription("Underground, sword and Pickblade hits and kills add Stone Skin stacks, reaching Resistance II.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stone Skin stacks one hit adds.", impact = "Higher values harden you faster in a fight.")
    int hitStacks = 1;
    @ConfigDoc(value = "Stone Skin stacks one kill adds, at levels 1, 2 and 3.", impact = "Higher values harden you faster on kills.")
    int[] killStacksByLevel = {3, 5, 7};
    @ConfigDoc(value = "Resistance tier these stacks reach whatever your Stone Skin level, at levels 1, 2 and 3.", impact = "Higher values allow stronger resistance; a higher Stone Skin cap still applies.")
    int[] tierCapByLevel = {1, 2, 2};
    @ConfigDoc(value = "How long the stacks last without a new hit, in milliseconds.", impact = "Higher values keep the stacks between fights.")
    long stackLifeMillis = 6_000L;
    @ConfigDoc(value = "How long after a counted hit a kill still counts as a sword kill, in milliseconds.", impact = "Higher values count kills that land later, such as bleed or Pickblade finishes.")
    long killWindowMillis = 2_000L;
  }
}
