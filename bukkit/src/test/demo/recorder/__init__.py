"""Batch recorder for the 26.4 Adapt gameplay library.

Environment:

    ADAPT_DEMO_MULTIPLEXOR   ServerMultiplexor checkout that holds start.sh.
                             Default: <Adapt root>/../ServerMultiplexor.
    ADAPT_DEMO_QUIET_AGENT   quiet-agent.jar, the Java agent that keeps every client window hidden, unfocused and
                             uncaptured. Required to launch a lane. It is built by Wormholes
                             src/test/client/build.sh into Wormholes/build/client-automator/quiet-agent.jar.
    ADAPT_DEMO_SERVER_JAR    Adapt Bukkit plugin jar for the stage server.
                             Default: newest build/libs/Adapt v* [CraftBukkit] *26.4.jar.
    ADAPT_DEMO_CLIENT_JAR    Adapt Fabric 26.4 mod jar for the modded and metal views.
                             Default: newest adapters/fabric/build/26.4/libs/Adapt v* [Fabric] 26.4+*.jar.
    ADAPT_DEMO_FIXTURE_JAR   AdaptGameplayFixture plugin jar. Default: build/libs/AdaptGameplayFixture.jar.
    ADAPT_DEMO_METAL_INSTANCE  Minecraft folder of the Prism instance the metal view copies its renderer jar and
                             config/mcopt.properties from (read only). Default: PrismLauncher/instances/
                             Fabulously Optimized 16.0.0-alpha.2 for 26.4 METAL/minecraft.

Every server instance and client process the recorder creates is listed in build/demo/stages.json; teardown only
removes what that file lists.
"""
