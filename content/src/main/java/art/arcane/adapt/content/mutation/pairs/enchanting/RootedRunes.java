package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Herbalism, third ability: an enchanted hoe in your hand ages the crops around you, one stage
 * for every two levels of Efficiency and Fortune it carries.
 */
public final class RootedRunes extends PairAbility<RootedRunes.Config> {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id FORTUNE = Id.minecraft("fortune");

  private final HerbalismGrowthPulses pulses = new HerbalismGrowthPulses(this, new ConcurrentHashMap<>(),
      new HerbalismGrowthPulses.Planner() {
        @Override
        public HerbalismGrowthPulses.Pulse plan(PlayerRef player, int level) {
          int steps = steps(player.inventory().mainHand(), level);
          return new HerbalismGrowthPulses.Pulse(getConfig().radius, steps > 0 ? getConfig().samples : 0, steps, 0D, false);
        }

        @Override
        public boolean grows(PlayerRef player, Id block) {
          return !AdaptApi.settings().isGrowthBlacklisted(block);
        }

        @Override
        public int foodFloor(PlayerRef player) {
          return 10;
        }

        @Override
        public void grew(PlayerRef player, BlockRef block, int stages) {
          runeStage(player, block, stages);
        }
      },
      (PlayerRef player, int grown) -> {
        if (grown > 0) {
          EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_RUNE_PULSE,
              FxArgs.builder().integer("grown", Math.min(grown * 2, 24)).build(), FxPriority.AMBIENT, player,
              (FxEmitter ignored) -> {
              });
        }
      });

  public RootedRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_hoe"));
    setInterval(10);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maximumStepsByLevel, level), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || pulses.hasDemand();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    pulses.tick();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.forget(e.player().uuid());
  }

  /** The pulses do the work on their own clock; nothing fires this. */
  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  /** A rune leaves the hoe for the crop it aged and climbs its stem, once per crop and growth. */
  private void runeStage(PlayerRef player, BlockRef block, int stages) {
    Loc base = block.location().add(0.5D, 0D, 0.5D);
    Vec3 hand = player.location().add(0D, 1.1D, 0D).position().subtract(base.position());
    BlockStateRef state = block.state();
    boolean ripe = state.age() >= 0 && state.age() >= state.maxAge();
    EnchantingCues.play(this, base, EnchantingDeclarations.CUE_RUNE_STAGE, FxArgs.builder().vector("from", hand)
        .integer("stages", stages).flag("ripe", ripe).build(), FxPriority.AMBIENT, player, (FxEmitter fallback) ->
            fallback.only(player).column(Particles.ENCHANT, 3, ripe ? 1D : 0.6D));
  }

  /** Growth stages each sample adds for the hoe in hand: one per two Efficiency and Fortune levels, up to the cap. */
  private int steps(ItemRef hoe, int level) {
    if (!ItemKinds.isHoe(hoe)) {
      return 0;
    }
    int levels = hoe.enchantmentLevel(EFFICIENCY) + hoe.enchantmentLevel(FORTUNE);
    return Math.min(byLevel(getConfig().maximumStepsByLevel, level), levels / 2);
  }

  @ConfigDescription("An enchanted hoe in your hand ages the crops around you by its Efficiency and Fortune.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most growth stages per spot at levels 1, 2 and 3.", impact = "Higher values grow crops faster.")
    int[] maximumStepsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around you the hoe reaches.", impact = "Higher values grow a wider field.")
    double radius = 6D;
    @ConfigDoc(value = "Spots tried each pulse.", impact = "Higher values grow more crops but cost more work.")
    int samples = 16;
  }
}
