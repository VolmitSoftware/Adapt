package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.TemporaryBlockJournal;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Architect, first ability: when Marrow Armor spends a bone, a bone block wall two blocks high rises
 * halfway to the attacker, cutting its line to you until the wall falls. The blocks cannot be broken for drops and go
 * back to air on their timer; each is journaled, so a crash cannot leave the wall behind.
 */
public final class BoneBulwark extends PairAbility<BoneBulwark.Config> {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final Id AIR = Id.minecraft("air");
  private static final int GROW_TICKS_PER_BLOCK = 2;

  private final MarrowSpends spends = new MarrowSpends();
  private final Set<BlockRef> raised = ConcurrentHashMap.newKeySet();
  private final TemporaryBlockJournal journal = new TemporaryBlockJournal(this, "tragoul-bone-bulwark",
      (BlockRef cell, int tag) -> {
        raised.remove(cell);
        TemporaryBlocks.release(cell);
        if (BONE_BLOCK.equals(cell.type())) {
          cell.setType(AIR, false);
        }
      });

  public BoneBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().wallMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && MarrowSpends.level(player) > 0) {
      spends.before(player, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || spends.after(player, e) <= 0D) {
      return;
    }
    LivingRef attacker = OverflowHeal.attacker(e, player);
    if (attacker != null && attacker.world().equals(player.world())) {
      fire(player, attacker, attacker.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Loc to = attacker.location();
    double distance = Math.sqrt(((to.x() - from.x()) * (to.x() - from.x())) + ((to.z() - from.z()) * (to.z() - from.z())));
    if (distance < getConfig().minimumDistance) {
      return Outcome.MISSED;
    }
    Loc middle = new Loc(from.world(), (from.x() + to.x()) / 2D, Math.min(from.y(), to.y()), (from.z() + to.z()) / 2D);
    BlockRef base = from.world().blockAt(middle);
    List<BlockRef> wall = new ArrayList<>();
    for (int up = 0; up < getConfig().wallHeight; up++) {
      BlockRef cell = base.relative(0, up, 0);
      if (cell.isAir() && canBlockPlace(player, cell.location())) {
        wall.add(cell);
      }
    }
    if (wall.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(1L, byLevel(getConfig().wallMillisByLevel, use.level()) / 50L);
    if (TragoulCues.registered()) {
      raiseRegistered(player, base, wall, ticks);
      return Outcome.INSTANT;
    }
    for (BlockRef cell : wall) {
      if (journal.journal(cell)) {
        cell.setType(BONE_BLOCK, false);
        raised.add(cell);
        TemporaryBlocks.hold(cell);
        AdaptApi.scheduler().runAt(cell.location(), () -> fall(cell), ticks);
      }
    }
    fx(base.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .column(Particles.WHITE_ASH, 10, wall.size())
        .sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 1F, 0.8F);
    return Outcome.INSTANT;
  }

  /** The registered bone wall grows up out of the ground a block at a time and removes itself on its own tick. */
  private void raiseRegistered(PlayerRef player, BlockRef base, List<BlockRef> wall, int ticks) {
    for (int index = 0; index < wall.size(); index++) {
      BlockRef cell = wall.get(index);
      int delay = index * GROW_TICKS_PER_BLOCK;
      AdaptApi.scheduler().runAt(cell.location(), () -> {
        int lifetime = Math.max(1, ticks - delay);
        if (cell.isAir() && TragOulDeclarations.BONE_WALL.place(cell, lifetime)) {
          TemporaryBlocks.hold(cell);
          AdaptApi.scheduler().runAt(cell.location(), () -> TemporaryBlocks.release(cell), lifetime);
        }
      }, Math.max(1, delay));
    }
    TragoulCues.play(this, base.center(), TragOulDeclarations.CUE_BONE_WALL,
        FxArgs.builder().integer("height", wall.size()).integer("ticks", ticks).build(), FxPriority.GAMEPLAY, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 1F, 0.8F));
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    if (raised.contains(e.block())) {
      e.setCancelled(true);
      fall(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    journal.on(e);
  }

  @Override
  protected void onRuntimeActivated() {
    journal.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    journal.stop();
    for (BlockRef cell : List.copyOf(raised)) {
      fall(cell);
    }
    super.unregister();
  }

  private void fall(BlockRef cell) {
    raised.remove(cell);
    TemporaryBlocks.release(cell);
    if (BONE_BLOCK.equals(cell.type())) {
      cell.setType(AIR, false);
    }
    journal.unjournal(cell);
  }

  @ConfigDescription("When Marrow Armor spends a bone, a bone block wall rises between you and the attacker for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the cover longer.")
    long[] wallMillisByLevel = {3_000L, 4_000L, 6_000L};
    @ConfigDoc(value = "Blocks of wall stacked at the midpoint.", impact = "Higher values cover taller attackers.")
    int wallHeight = 2;
    @ConfigDoc(value = "Closest an attacker can be, in blocks, for the wall to rise; nearer ones are already on you.", impact = "Higher values only wall off attackers farther away.")
    double minimumDistance = 3D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
