package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * The pack with no statue, for effects turned off or a server whose effects mode draws no displays: the golem goes
 * with a few chips of its block and the owner hears the pickup as the item arrives at once.
 */
final class BarePack implements PackShow {
  private final ContentComponent owner;
  private final PlayerRef player;
  private final Loc at;
  private final Id block;

  BarePack(ContentComponent owner, PlayerRef player, Loc at, Id block) {
    this.owner = owner;
    this.player = player;
    this.at = at;
    this.block = block;
  }

  @Override
  public void start() {
  }

  @Override
  public void commit() {
  }

  @Override
  public CompletionStage<Void> sealed() {
    return CompletableFuture.completedFuture(null);
  }

  @Override
  public void abort() {
  }

  @Override
  public void packed(Runnable deliver) {
    try {
      StasisFx.crack(owner, at, player, block);
      StasisFx.pickup(owner, player);
    } finally {
      deliver.run();
    }
  }

  @Override
  public void failed() {
  }
}
