package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthSmokePellet;
import art.arcane.adapt.content.adaptation.stealth.upgraded.SmokePellet;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Crafting leading Stealth, second ability: when a mob first spots you while you are unseen, a smoke pellet from your
 * pack bursts at your feet, the mob loses you and you stay unseen to it. Without Phantom Decoy this also teaches the
 * pellet recipe.
 */
public final class SmokeHem extends PairAbility<SmokeHem.Config> {
  private static final Id BREEZE_DEFLECT = Id.minecraft("entity.breeze.deflect");
  private static final Id SMOKE = Id.minecraft("black_concrete_powder");
  private static final int SMOKE_TICKS = 18;
  private final List<Subscription> hooks = new ArrayList<>();

  public SmokeHem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_star"));
    requires(StealthCore.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
    statLore(v, Format.f(getConfig().spotRange, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(StealthCore.onSpotted(getId(), this::spotted));
    hooks.add(StealthSmokePellet.unlockRecipe(getId(), (PlayerRef player) -> getActiveLevel(player) > 0));
  }

  @Override
  public void unregister() {
    hooks.forEach(Subscription::cancel);
    hooks.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** True keeps the player unseen by {@code mob}: a pellet is in the pack, the mob is near and the hem is ready. */
  private boolean spotted(PlayerRef player, MobRef mob) {
    if (getActiveLevel(player) <= 0 || !mob.location().sameWorld(player.location())
        || mob.location().distance(player.location()) > getConfig().spotRange || !readyToFire(player)
        || CarriedSupply.find(player, SmokeHem::pellet) == null) {
      return false;
    }
    return fire(player, mob, player.location(), false, mob);
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef mob = context(MobRef.class);
    PlayerRef player = use.player();
    if (mob == null || CarriedSupply.take(player, SmokeHem::pellet, getConfig().pelletsPerSave) < getConfig().pelletsPerSave) {
      return Outcome.MISSED;
    }
    LoseTarget.drop(mob);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc feet = player.location();
    cue(feet, new FxCue(CraftingPairCues.SMOKE_HEM, FxArgs.builder().vector("toward",
            mob.location().position().subtract(feet.position()).withY(0D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.LARGE_SMOKE, 6, 0D, 0.2D, 0D, 0.35D, 0.01D)
            .particle(Particles.SMOKE, 10, 0D, 0.1D, 0D, 0.5D, 0.02D)
            .chord(Sounds.BLOCK_FIRE_EXTINGUISH, 0.3F, 1.4F, BREEZE_DEFLECT, 0.3F, 1.2F));
    GearRigs.shock(this, feet, 0.5D, 2.3D, SMOKE, SMOKE_TICKS, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    return Outcome.QUIET;
  }

  private static boolean pellet(ItemRef stack) {
    return SmokePellet.ITEM.is(stack);
  }

  @ConfigDescription("A mob that spots you while you are unseen loses you again, for a smoke pellet from your pack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks within which a mob that spots you triggers the hem.", impact = "Higher values save you from mobs spotting you from farther away.")
    double spotRange = 16D;
    @ConfigDoc(value = "Smoke pellets spent per save.", impact = "Higher values make each save cost more pellets.")
    int pelletsPerSave = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 14_000L, 8_000L};
    }
  }
}
