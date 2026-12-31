package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Axes, first ability: a mob that dies carrying Sundering Cleave's shred bursts in a harder blood nova,
 * more for each stack, and every mob that nova hits is shredded by the same stacks. From level 2 a player the nova hits
 * while blocking cannot raise the shield for a few seconds.
 */
public final class SplinteredBones extends PairAbility<SplinteredBones.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final long CARRY_MILLIS = 5_000L;

  private final Map<UUID, Carried> carried = new ConcurrentHashMap<>();
  private Subscription novaHook = Subscription.NONE;

  public SplinteredBones(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(TragoulCorpseExplosion.ID, SunderingCleave.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusPerStackByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().shieldBreakLevel), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    novaHook = PlagueNova.onNova(new PlagueNova.NovaListener() {
      @Override
      public void burst(PlayerRef owner, LivingRef corpse, @Nullable ItemRef weapon, List<LivingRef> targets) {
        passShred(owner, corpse, targets);
      }
    });
  }

  @Override
  public void unregister() {
    novaHook.cancel();
    carried.clear();
    super.unregister();
  }

  /** Stamps the dying mob's nova with its shred, before Plague Nova reads the stamp on the same death. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef corpse = e.entity();
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (killer == null || cleave == null || getActiveLevel(killer) <= 0 || corpse instanceof PlayerRef) {
      return;
    }
    int stacks = cleave.stacks(killer, corpse);
    if (stacks <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    carried.values().removeIf((Carried old) -> now - old.at() > CARRY_MILLIS);
    carried.put(corpse.uuid(), new Carried(stacks, now));
    NovaBursts.scale(corpse, 1D + stacks * byLevel(getConfig().bonusPerStackByLevel, getActiveLevel(killer)), 0D);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef victim = NovaBursts.novaVictim(e, player);
    if (victim instanceof PlayerRef blocker && blocker.isBlocking()
        && getActiveLevel(player) >= getConfig().shieldBreakLevel) {
      fire(player, blocker, blocker.location(), false);
    }
  }

  private void passShred(PlayerRef owner, LivingRef corpse, List<LivingRef> targets) {
    Carried stacks = carried.remove(corpse.uuid());
    if (stacks == null || getActiveLevel(owner) <= 0) {
      return;
    }
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave == null) {
      return;
    }
    int struck = 0;
    for (LivingRef target : targets) {
      if (target instanceof PlayerRef || !canDamageTarget(owner, target)) {
        continue;
      }
      struck++;
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          cleave.applyStacks(owner, target, stacks.stacks(), getConfig().shredTicks);
        }
      });
    }
    Loc at = corpse.location().add(0D, corpse.height() * 0.5D, 0D);
    TragoulCues.play(this, at, TragOulDeclarations.CUE_SPLINTERED_BONES,
        FxArgs.builder().integer("stacks", stacks.stacks()).build(), FxPriority.COMBAT, owner,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG)), 6, 0D, 0D, 0D, 0.5D, 0.1D)
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(BONE_BLOCK)), 6, 0D, 0D, 0D, 0.5D, 0.1D)
            .burst(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.9F), 6, 0.6D)
            .sound(Sounds.ITEM_SHIELD_BREAK, 0.6F, 0.6F));
    addStat(owner, "tragoul.splintered-bones.chains", struck);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof PlayerRef blocker) || !blocker.isBlocking()) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(blocker, () -> blocker.setCooldown(SHIELD,
        Math.max(blocker.cooldownTicks(SHIELD), getConfig().shieldDisableTicks)));
    Loc at = blocker.location().add(0D, blocker.height() * 0.6D, 0D);
    TragoulCues.play(this, at, TragOulDeclarations.CUE_SPLINTERED_BONES,
        FxArgs.builder().flag("shield", true).build(), FxPriority.COMBAT, use.player(),
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 0.6F));
    return Outcome.QUIET;
  }

  private record Carried(int stacks, long at) {
  }

  @ConfigDescription("A mob that dies carrying Sundering Cleave's shred bursts harder for each stack and passes the shred to the mobs its nova hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra nova damage per shred stack the corpse carried, as a share, at levels 1, 2 and 3.", impact = "Higher values make every shredded corpse burst harder.")
    double[] bonusPerStackByLevel = {0.15D, 0.20D, 0.25D};
    @ConfigDoc(value = "Ticks the shred the nova passes on lasts.", impact = "Higher values keep armor open longer.")
    int shredTicks = 120;
    @ConfigDoc(value = "Lowest level at which a player the nova hits while blocking cannot raise the shield.", impact = "Lower values break shields sooner.")
    int shieldBreakLevel = 2;
    @ConfigDoc(value = "Ticks a knocked down shield cannot be raised.", impact = "Higher values keep shields down longer.")
    int shieldDisableTicks = 60;
  }
}
