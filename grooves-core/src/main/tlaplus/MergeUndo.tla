---- MODULE MergeUndo ----
EXTENDS Integers, Sequences

\* One aggregate pair merges at version 2 and reverts both markers at version 4.
\* Target queries after the undo can start from a cached snapshot of the merge.
VARIABLES sourceVersions, targetVersions, queried, at, cacheFrom,
          resultAggregate, resultVersion, applied, deprecated

vars == <<sourceVersions, targetVersions, queried, at, cacheFrom,
          resultAggregate, resultVersion, applied, deprecated>>

Source == 1
Target == 2
MergeAt == 2
UndoAt == 4
LastVersion == 5

Id(aggregate, version) == 2 * (version - 1) + aggregate
Version(event) == (event + 1) \div 2
Marker(aggregate) == Id(aggregate, MergeAt)
Undo(aggregate) == Id(aggregate, UndoAt)
Versions(aggregate) == IF aggregate = Source THEN sourceVersions ELSE targetVersions
Has(items, value) == \E i \in DOMAIN items : items[i] = value

RECURSIVE Read(_, _, _)
Read(aggregates, after, through) ==
    IF through <= after THEN <<>>
    ELSE LET Include(aggregate) ==
                 aggregate \in aggregates /\
                 (through \in {MergeAt, UndoAt} \/ Has(Versions(aggregate), through))
         IN Read(aggregates, after, through - 1) \o
            (IF Include(Source) THEN <<Id(Source, through)>> ELSE <<>>) \o
            (IF Include(Target) THEN <<Id(Target, through)>> ELSE <<>>)

RemovePair(events) ==
    SelectSeq(events, LAMBDA e : e # Marker(Source) /\ e # Marker(Target))

Replay ==
    LET cached == cacheFrom # 0
        suffix == Read({queried}, IF cached THEN MergeAt ELSE 0, at)
        rebuild == cached /\ Has(suffix, Undo(queried)) /\ ~Has(suffix, Marker(queried))
        events == IF rebuild THEN Read({queried}, 0, at) ELSE suffix
        active == IF Has(events, Undo(queried))
                  THEN SelectSeq(events, LAMBDA e : e # Undo(queried) /\ e # Marker(queried))
                  ELSE events
        follow == Has(active, Marker(Source))
        replayed == IF follow THEN Read({Source, Target}, 0, at) ELSE active
        recordedMerge == Has(replayed, Marker(Target))
        retainedCache == cached /\ ~rebuild
        cacheEvents == IF retainedCache
                       THEN RemovePair(Read(IF cacheFrom = Source THEN {Source, Target} ELSE {Target}, 0, MergeAt))
                       ELSE <<>>
    IN [aggregate |-> IF follow THEN Target ELSE queried,
        version   |-> IF follow THEN Version(replayed[Len(replayed)]) ELSE Version(events[Len(events)]),
        events    |-> cacheEvents \o (IF recordedMerge THEN RemovePair(replayed) ELSE replayed),
        merge     |-> retainedCache \/ recordedMerge]

NormalVersions == {<<1>>, <<1, 3>>, <<1, 5>>, <<1, 3, 5>>}

Init ==
    /\ sourceVersions \in NormalVersions
    /\ targetVersions \in NormalVersions
    /\ queried \in {Source, Target}
    /\ at \in 1..LastVersion
    /\ cacheFrom \in (IF queried = Target /\ at >= UndoAt THEN {0, Source, Target} ELSE {0})
    /\ resultAggregate = Replay.aggregate
    /\ resultVersion = Replay.version
    /\ applied = Replay.events
    /\ deprecated = Replay.merge

Next == UNCHANGED vars

\* Compare the replay procedure to the visible history on either side of undo.
SnapshotMatchesHistory ==
    IF queried = Source /\ at \in MergeAt..(UndoAt - 1)
    THEN /\ resultAggregate = Target
         /\ resultVersion = (IF at = 3 /\ (Has(sourceVersions, 3) \/ Has(targetVersions, 3)) THEN 3 ELSE MergeAt)
         /\ applied = RemovePair(Read({Source, Target}, 0, at))
         /\ deprecated
    ELSE LET visible == SelectSeq(Versions(queried), LAMBDA v : v <= at)
             lastNormal == visible[Len(visible)]
             lastMarker == IF at >= UndoAt THEN UndoAt ELSE IF at >= MergeAt THEN MergeAt ELSE 1
         IN /\ resultAggregate = queried
            /\ resultVersion = IF lastNormal > lastMarker THEN lastNormal ELSE lastMarker
            /\ applied = [i \in DOMAIN visible |-> Id(queried, visible[i])]
            /\ deprecated = (queried = Target /\ at \in MergeAt..(UndoAt - 1))

BindingTypeOK ==
    /\ sourceVersions \in Seq(Int)
    /\ targetVersions \in Seq(Int)
    /\ queried \in Int
    /\ at \in Int
    /\ cacheFrom \in Int
    /\ resultAggregate \in Int
    /\ resultVersion \in Int
    /\ applied \in Seq(Int)
    /\ deprecated \in BOOLEAN
====
