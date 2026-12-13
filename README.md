# InControl
Be In Control of Mob Spawns and others

You can find the documentation for InControl here: [InControl Documentation](https://mcjty.eu/docs/mods/control-mods)

## Debug a mob that spawned unexpectedly

1. Run `/incontrol debug` **before** reproducing the spawn. The server records
   the `spawn.json` checks for every mob while debug mode is on.
2. Look at the mob from within 32 blocks and press **I** or run
   `/incontrol debug mob`. With In Control installed on the client, you can
   rebind **Debug mob spawn** under **Controls → Key Binds → In Control**.
   You can also select one entity with a command such as
   `/incontrol debug mob @e[type=minecraft:zombie,sort=nearest,limit=1]`.
   Inspection requires permission level 2. Scroll up in chat to read longer reports.
3. Run `/incontrol debug` again to stop recording and free the history.
   Reloading In Control rules and stopping the server also clear the history.

The first line shows the mob ID, coordinates and spawn type from the
earliest recorded spawn stage. Each stage lists its rules underneath.
A later rejoin has its own label and leaves the original header intact.

The report and server log count entries in `spawn.json` from **#1**.
If the third entry is the first active `onjoin` rule, it still appears
as **#3** in the report and `Join Rule 3` in the log.
`/incontrol showstats` counts from **#1** separately in each file.
The Spawner section keeps the original `spawner.json` numbers across
dimensions. A rule that runs in several dimensions has one combined count.

Each stage shows the first failed condition for each rule it evaluated.
For example, `#2 failed minheight=80 (actual 64)` means rule #2 required a
height of at least 80 and the mob was at Y=64 when the rule ran. A match
shows its result and whether evaluation continued. The report lists only
rules that ran, so inactive phases and stopping matches can leave gaps
in the numbering.

Some spawns never run the default `position` stage. If you see
`position - no event recorded` followed by `finalize` or `onjoin`, check
the rule's `when` setting. A stage with no matches leaves the event
unchanged. A matched rule with result `DEFAULT` can still perform actions.

Inspecting a mob reads its saved results, including the original random
roll on a failed chance check. It cannot reconstruct an earlier spawn.
The server keeps these reports in memory during the debug session, so
turn debugging off when you finish. The usual match messages still go
to the server log.

## Debug a mob that was denied

Enable `/incontrol debug` before the spawn attempt. You can then inspect
denials without targeting a mob. Both commands require permission level 2.

- `/incontrol debug lastfail minecraft:zombie` shows the latest zombie
  spawn blocked by `spawn.json`.
- `/incontrol debug lastfail minecraft:zombie 3` shows the latest zombie
  spawn blocked by rule #3, even if another rule blocked a later attempt.

The report ends at the stage that blocked the attempt, for example
`finalize - denied by #3`. With `continue`, the last matching `position`
rule decides the outcome. At `finalize` and `onjoin`, the first denial
remains in effect. A failed condition alone does not block a spawn.
Vanilla spawn checks and cancellations by other mods are outside this report.

The server keeps only the latest denial for each mob type and denying rule
across all dimensions. The unfiltered command reads the newest of those
reports. Turning off debug mode, reloading the rules or stopping the server
clears them.
