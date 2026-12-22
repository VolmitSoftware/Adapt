package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Hunter leading Axes, second ability: a Worldsplitter throw that strikes a creature marks it as the hunt's opening,
 * with Apex Predator stacks, the blood trail and Sundering Cleave's full shred at once.
 */
public final class MarkingThrow extends PairAbility<MarkingThrow.Config> {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id AXE_SCRAPE = Id.minecraft("item.axe.scrape");

  private Subscription hitHook = Subscription.NONE;

  public MarkingThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
    requires(Worldsplitter.ID, ApexPredator.ID, StalkersTrail.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    hitHook = Worldsplitter.onHit(this::hit);
  }

  @Override
  public void unregister() {
    hitHook.cancel();
    super.unregister();
  }

  void hit(PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) {
    if (phase == Worldsplitter.Phase.OUTBOUND && !killed && !target.isDead() && getActiveLevel(owner) > 0) {
      fire(owner, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int stacks = HunterRamp.raise(player, target, byLevel(getConfig().stacksByLevel, level));
    StalkersTrail stalkers = HunterKit.stalkers(player);
    boolean trailed = stalkers != null && !(target instanceof PlayerRef) && stalkers.refresh(player, target);
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    int cleaveLevel = cleave == null ? 0 : cleave.getActiveLevel(player);
    int shred = cleaveLevel <= 0 ? 0 : cleave.getMaxStacks(cleaveLevel);
    if (shred > 0) {
      AdaptApi.scheduler().runEntity(target, () -> cleave.shred(player, target, shred));
    }
    if (stacks <= 0 && !trailed && shred <= 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Loc at = FxAnchors.contact(target, player.location());
    cue(at, new FxCue(HunterPairCues.MARKING_THROW, FxArgs.builder().vector("from", player.location().position())
            .integer("stacks", stacks).flag("trailed", trailed).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG)), 6, 0D, 0D, 0D, 0.2D, 0.05D)
            .burst(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), 4 + stacks, 0.25D)
            .sound(AXE_SCRAPE, 0.8F, 0.8F));
    addStat(player, "hunter.marking-throw.marks", 1);
    return Outcome.QUIET;
  }

  @ConfigDescription("An axe you throw marks what it hits: Apex Predator stacks, the blood trail and Sundering Cleave's full shred.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Apex Predator stacks a thrown axe adds to what it hits at levels 1, 2 and 3.", impact = "Higher values open melee further up the ramp.")
    int[] stacksByLevel = {3, 4, 5};

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
