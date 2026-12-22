---- MODULE ChainedMergeUndo ----
EXTENDS Integers, Sequences

\* A joins B, B joins C, then each side of B -> C is reverted.
\* Each pair of markers can be at the same version or in either order.
\* Query during or after either the undo or restoration of B -> C.
VARIABLES aLeavesAt, bAcquiresAt, bLeavesAt, cAcquiresAt, bUndoAt, cUndoAt,
          bRestoreAt, cRestoreAt, normalEvents, queried, at, cacheFrom, cacheAt,
          followRedirect, owners, raw, seed,
          resultAggregate, resultVersion, applied, deprecated, redirected, done

inputs == <<aLeavesAt, bAcquiresAt, bLeavesAt, cAcquiresAt, bUndoAt, cUndoAt,
            bRestoreAt, cRestoreAt, normalEvents, queried, at, cacheFrom, cacheAt, followRedirect>>
replay == <<owners, raw, seed>>
result == <<resultAggregate, resultVersion, applied, deprecated, redirected, done>>
vars == <<inputs, replay, result>>

A == 1
B == 2
C == 3
LastUndoQuery == 10
LastVersion == 13

Id(owner, version) == 3 * (version - 1) + owner
Version(event) == (event + 2) \div 3
Owner(event) == event - 3 * (Version(event) - 1)
Has(items, value) == \E i \in DOMAIN items : items[i] = value
Later(left, right) == IF left > right THEN left ELSE right
Earlier(left, right) == IF left < right THEN left ELSE right

ALeaves == Id(A, aLeavesAt)
BAcquires == Id(B, bAcquiresAt)
BLeaves == Id(B, bLeavesAt)
CAcquires == Id(C, cAcquiresAt)
BUndo == Id(B, bUndoAt)
CUndo == Id(C, cUndoAt)
BRestore == Id(B, bRestoreAt)
CRestore == Id(C, cRestoreAt)
HasRestoration == bRestoreAt # 0
BRestored == HasRestoration /\ bRestoreAt <= at
CRestored == HasRestoration /\ cRestoreAt <= at
Restored == BRestored /\ CRestored
BUndoActive == ~BRestored /\ bUndoAt <= at
CUndoActive == ~CRestored /\ cUndoAt <= at
MergeMarkers == {ALeaves, BAcquires, BLeaves, CAcquires}
Markers == MergeMarkers \cup {BUndo, CUndo} \cup
           (IF HasRestoration THEN {BRestore, CRestore} ELSE {})

Read(selected, after, through) ==
    SelectSeq([e \in 1..(3 * through) |-> e],
              LAMBDA e : /\ Owner(e) \in selected
                         /\ Version(e) > after
                         /\ (e \in Markers \/ Has(normalEvents, e)))

Empty(owner) == [aggregate |-> owner, version |-> 0, applied |-> <<>>, deprecated |-> <<>>]

Apply(initial, stream, active) ==
    [aggregate |-> initial.aggregate,
     version |-> IF stream = <<>> THEN initial.version ELSE Version(stream[Len(stream)]),
     applied |-> initial.applied \o SelectSeq(active, LAMBDA e : e \notin Markers),
     deprecated |-> initial.deprecated \o
                    (IF Has(active, BAcquires) THEN <<A>> ELSE <<>>) \o
                    (IF Has(active, CAcquires) THEN <<B>> ELSE <<>>)]

Active(stream) ==
    LET canceled == (IF Has(stream, BRestore) THEN {BRestore, BUndo}
                     ELSE IF Has(stream, BUndo) THEN {BUndo, BLeaves} ELSE {}) \cup
                    (IF Has(stream, CRestore) THEN {CRestore, CUndo}
                     ELSE IF Has(stream, CUndo) THEN {CUndo, CAcquires} ELSE {})
    IN SelectSeq(stream, LAMBDA e : e \notin canceled)

Cache ==
    IF cacheFrom = 0 THEN Empty(queried)
    ELSE LET prefix == Read({queried, cacheFrom}, 0, cacheAt)
         IN Apply(Empty(queried), prefix, Active(prefix))

CacheVersions ==
    IF cacheFrom = 0 THEN {0}
    ELSE LET merge == IF queried = B THEN Later(aLeavesAt, bAcquiresAt) ELSE Later(bLeavesAt, cAcquiresAt)
             undo == Later(bUndoAt, cUndoAt)
             firstRestore == Earlier(bRestoreAt, cRestoreAt)
         IN {merge} \cup
            (IF queried = B /\ cUndoAt < bUndoAt /\ cUndoAt <= at THEN {cUndoAt} ELSE {}) \cup
            (IF undo <= at /\ (queried = B \/ cacheFrom = C) THEN {undo} ELSE {}) \cup
            (IF HasRestoration /\ firstRestore <= at /\ (queried = B \/ cacheFrom = C)
             THEN {firstRestore} ELSE {})

Converse(event) == IF event = ALeaves THEN BAcquires ELSE CAcquires
Pending ==
    LET active == Active(raw)
    IN {e \in {ALeaves, BLeaves} : /\ Has(active, e)
                                   /\ ~Has(active, Converse(e))
                                   /\ (followRedirect /\ e = BLeaves => ~CUndoActive)}

Redirect ==
    LET cause == CHOOSE e \in Pending : \A other \in Pending : e <= other
        destination == Owner(Converse(cause))
    IN /\ resultAggregate' = destination
       /\ IF ~followRedirect
          THEN /\ resultVersion' = Version(Converse(cause))
               /\ redirected' = TRUE
               /\ done' = TRUE
               /\ UNCHANGED replay
          ELSE /\ owners' = owners \cup {destination}
               /\ raw' = Read(owners', 0, at)
               /\ seed' = Empty(destination)
               /\ UNCHANGED <<resultVersion, redirected, done>>
       /\ UNCHANGED <<applied, deprecated>>

Finish ==
    LET snapshot == Apply(seed, raw, Active(raw))
    IN /\ resultAggregate' = snapshot.aggregate
       /\ resultVersion' = snapshot.version
       /\ applied' = snapshot.applied
       /\ deprecated' = snapshot.deprecated
       /\ done' = TRUE
       /\ UNCHANGED <<replay, redirected>>

NormalVersions == {<<1>>, <<1, 4, 7, LastUndoQuery, LastVersion>>}
History(versions) ==
    SelectSeq([e \in 1..(3 * LastVersion) |-> e],
              LAMBDA e : Has(versions[Owner(e)], Version(e)))
Histories == {History(versions) : versions \in [{A, B, C} -> NormalVersions]}

Init ==
    \* The first merge, second merge, and undo occupy disjoint version ranges.
    /\ \E pair \in {<<2, 2>>, <<2, 3>>, <<3, 2>>} : aLeavesAt = pair[1] /\ bAcquiresAt = pair[2]
    /\ \E pair \in {<<5, 5>>, <<5, 6>>, <<6, 5>>} : bLeavesAt = pair[1] /\ cAcquiresAt = pair[2]
    /\ \E pair \in {<<8, 8>>, <<8, 9>>, <<9, 8>>} : bUndoAt = pair[1] /\ cUndoAt = pair[2]
    /\ \E pair \in {<<0, 0>>, <<11, 12>>, <<12, 11>>} : bRestoreAt = pair[1] /\ cRestoreAt = pair[2]
    /\ normalEvents \in Histories
    /\ queried \in {A, B, C}
    /\ at \in (IF HasRestoration THEN Earlier(bRestoreAt, cRestoreAt)..LastVersion
                 ELSE Earlier(bUndoAt, cUndoAt)..LastUndoQuery)
    /\ cacheFrom \in CASE queried = A -> {0}
                       [] queried = B -> {0, A, B}
                       [] queried = C -> {0, B, C}
    /\ cacheAt \in CacheVersions
    /\ followRedirect \in (IF queried # C /\ ~Restored /\ (HasRestoration \/ at < Later(bUndoAt, cUndoAt))
                            THEN BOOLEAN ELSE {TRUE})
    /\ owners = {queried}
    /\ LET cached == Cache
           history == Read(owners, 0, at)
           rebuild == cached.version # 0 /\ (\E marker \in MergeMarkers : Has(history, marker))
       IN /\ seed = (IF rebuild THEN Empty(queried) ELSE cached)
          /\ raw = (IF rebuild THEN history ELSE Read(owners, seed.version, at))
    /\ resultAggregate = queried
    /\ resultVersion = 0
    /\ applied = <<>>
    /\ deprecated = <<>>
    /\ redirected = FALSE
    /\ done = FALSE

Next ==
    /\ UNCHANGED inputs
    /\ IF done THEN UNCHANGED <<replay, result>>
       ELSE IF Pending # {} THEN Redirect ELSE Finish

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
QueryTerminates == <>done

ManualRedirectMatchesHistory ==
    done =>
        /\ redirected = (~followRedirect /\ (queried = A \/ (queried = B /\ ~BUndoActive)))
        /\ redirected =>
            /\ resultAggregate = (IF queried = A THEN B ELSE C)
            /\ resultVersion = (IF queried = A THEN bAcquiresAt ELSE cAcquiresAt)
            /\ applied = <<>>
            /\ deprecated = <<>>

VisibleNormal(selected) ==
    SelectSeq(normalEvents, LAMBDA e : Owner(e) \in selected /\ Version(e) <= at)

FirstLinkSurvives ==
    done /\ ~redirected /\ ~Restored /\ queried \in {A, B} =>
        /\ resultAggregate = B
        /\ deprecated = <<A>>

SecondLinkUndone ==
    done /\ queried = C /\ CUndoActive =>
        LET visible == VisibleNormal({C})
        IN /\ resultAggregate = C
           /\ resultVersion = Later(cUndoAt, Version(visible[Len(visible)]))
           /\ applied = visible
           /\ deprecated = <<>>

PartialRestorationKeepsSecondLinkUndone ==
    done /\ ~redirected /\ HasRestoration /\ ~Restored =>
        IF queried = C
        THEN /\ resultAggregate = C
             /\ applied = VisibleNormal({C})
             /\ deprecated = (IF CRestored THEN <<B>> ELSE <<>>)
        ELSE /\ resultAggregate = B
             /\ applied = VisibleNormal(IF queried = A THEN {A, B} ELSE {B})
             /\ deprecated = <<A>>

SecondLinkRestored ==
    done /\ Restored /\ queried \in {A, B} =>
        /\ ~redirected
        /\ resultAggregate = C
        /\ applied = VisibleNormal(IF queried = A THEN {A, B, C} ELSE {B, C})
        /\ deprecated = <<A, B>>

CacheMatchesCold ==
    done /\ ~redirected =>
        LET joined == Restored /\ queried # C
            selected == (IF queried = A THEN {A, B} ELSE {queried}) \cup (IF joined THEN {C} ELSE {})
            visible == VisibleNormal(selected)
            bMarker == IF BRestored THEN bRestoreAt ELSE IF BUndoActive THEN bUndoAt ELSE bLeavesAt
            cMarker == IF CRestored THEN cRestoreAt ELSE IF CUndoActive THEN cUndoAt ELSE cAcquiresAt
            marker == IF joined THEN Later(bMarker, cMarker) ELSE IF queried = C THEN cMarker ELSE bMarker
            coldDeprecated == IF joined THEN <<A, B>>
                              ELSE IF queried = C THEN IF CUndoActive THEN <<>> ELSE <<B>> ELSE <<A>>
        IN /\ resultAggregate = (IF queried = C \/ joined THEN C ELSE B)
           /\ resultVersion = Later(marker, Version(visible[Len(visible)]))
           /\ applied = visible
           /\ deprecated = coldDeprecated

BindingTypeOK ==
    /\ aLeavesAt \in Int
    /\ bAcquiresAt \in Int
    /\ bLeavesAt \in Int
    /\ cAcquiresAt \in Int
    /\ bUndoAt \in Int
    /\ cUndoAt \in Int
    /\ bRestoreAt \in Int
    /\ cRestoreAt \in Int
    /\ normalEvents \in Seq(Int)
    /\ queried \in Int
    /\ at \in Int
    /\ cacheFrom \in Int
    /\ cacheAt \in Int
    /\ followRedirect \in BOOLEAN
    /\ resultAggregate \in Int
    /\ resultVersion \in Int
    /\ applied \in Seq(Int)
    /\ deprecated \in Seq(Int)
    /\ redirected \in BOOLEAN
    /\ done \in BOOLEAN
====
