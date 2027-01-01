package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Unarmed leading Excavation, first ability: every natural soft block you dig stores Earth; the clap spends it as a
 * storm of clods that hits every creature in the cone once, wherever you stand.
 */
public final class EarthClap extends ClapAbility<EarthClap.Config> {
  static final Id CUE = UnarmedDeclarations.cue("earth_clap");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id DIRT = Id.minecraft("dirt");

  public EarthClap(MutationSlot slot) {
    super(slot, Config.class, DIRT);
    EarthStore.attach(this);
  }

  @Override
  public void unregister() {
    EarthStore.detach();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Digging a natural soft block by hand or with a shovel stores Earth; Landshaper's extra blocks report the same event. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    BlockRef block = e.block();
    if (level <= 0 || e.isCancelled() || !ExcavationSoftFall.isSoftGround(block.type()) || XpProvenance.isPlayerPlaced(block)
        || Mutations.farmed(block) || !(UnarmedKit.bareHanded(player) || ItemKinds.isShovel(player.inventory().mainHand()))) {
      return;
    }
    if (EarthStore.add(player, getConfig().earthPerBlock, byLevel(getConfig().capByLevel, level)) > 0) {
      show(player, level);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    int level = use.level();
    if (EarthStore.get(player) < c.perClap) {
      return Outcome.MISSED;
    }
    List<LivingRef> targets = inCone(player);
    if (targets.size() > byLevel(c.maxTargetsByLevel, level)) {
      targets = targets.subList(0, byLevel(c.maxTargetsByLevel, level));
    }
    if (targets.isEmpty()) {
      return Outcome.MISSED;
    }
    EarthStore.spend(player, c.perClap);
    double damage = byLevel(c.damageByLevel, level);
    int slowTicks = (int) Math.max(1L, c.slowMillis / 50L);
    BlockRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    Id block = ExcavationSoftFall.isSoftGround(ground.type()) ? ground.type() : DIRT;
    for (LivingRef target : targets) {
      AbilityDamage.deal(target, damage, player);
      target.addEffect(EffectInstance.of(SLOWNESS, slowTicks, c.slowAmplifier));
      impact(player, target, block);
    }
    release(player, 0D);
    Vec3 look = UnarmedKit.flatLook(player);
    cue(player.location(), new FxCue(CUE, FxArgs.builder().vector("direction", look).number("range", c.range)
            .id("block", block).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(ground.state()), 16, 0.6D, 0.3D, 0.6D, 0.15D, 0D)
            .chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.8F, Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.7F, 0.9F));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    show(player, level);
    return Outcome.QUIET;
  }

  private void impact(PlayerRef player, LivingRef target, Id block) {
    Loc at = target.location().add(0D, target.height() * 0.5D, 0D);
    cue(at, new FxCue(CUE, FxArgs.builder().flag("impact", true).id("block", block).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.blockCrack(target.world().blockAt(at).state()), 8,
            0.3D, 0.4D, 0.3D, 0.1D, 0D));
  }

  private void show(PlayerRef player, int level) {
    HudStatus.ambient(player, this, TextFormat.GOLD + Text.key(PairMessages.signatureKey(getSlot()) + ".earth").resolve(player)
        + " " + EarthStore.get(player) + "/" + byLevel(getConfig().capByLevel, level));
  }

  @ConfigDescription("Digging natural soft ground stores Earth; the clap spends it as clods that hit everything in the cone once.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Earth stored per natural soft block dug.", impact = "Higher values fill the store faster.")
    int earthPerBlock = 1;
    @ConfigDoc(value = "Earth one clap spends.", impact = "Higher values empty the store faster.")
    int perClap = 6;
    @ConfigDoc(value = "Most Earth stored at levels 1, 2 and 3.", impact = "Higher values let you bank more claps and armor.")
    int[] capByLevel = {64, 96, 128};
    @ConfigDoc(value = "Damage to each creature the clap hits at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most creatures one clap hits at levels 1, 2 and 3.", impact = "Higher values reach bigger crowds.")
    int[] maxTargetsByLevel = {6, 8, 10};
    @ConfigDoc(value = "Milliseconds the slowness on a hit creature lasts.", impact = "Higher values keep them slowed longer.")
    long slowMillis = 2_000L;
    @ConfigDoc(value = "Slowness amplifier on a hit creature; 1 is Slowness II.", impact = "Higher values slow them harder.")
    int slowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
