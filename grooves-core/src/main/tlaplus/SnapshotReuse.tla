---- MODULE SnapshotReuse ----
EXTENDS Integers, Sequences, TLC

\* Query once and persist the result, then query again with and without reuse.
\* Only completed prefixes are cache candidates. An early RETURN can occur on
\* the second query, including between events with the same timestamp.
VARIABLES acquiredAt, undoMerge, undoNormal, cacheFrom, cacheAt, queried, at, follow,
          stop, cache, result, applied, deprecated, cursor, redirected, done

vars == <<acquiredAt, undoMerge, undoNormal, cacheFrom, cacheAt, queried, at, follow,
          stop, cache, result, applied, deprecated, cursor, redirected, done>>
A == 1
B == 2
EventOwner(e) == IF e \in {1, 5, 8} THEN A ELSE B
Version(e) ==
    CASE e \in {1, 2} -> 1
      [] e \in {3, 4} -> 2
      [] e = 5 -> 3
      [] e = 6 -> acquiredAt
      [] e = 7 -> 4
      [] e \in {8, 9, 11} -> 5
      [] e = 10 -> 6
      [] OTHER -> 0
Normal == {1, 2, 3, 4, 7, 10}
Before(e, f) == Version(e) < Version(f) \/ (Version(e) = Version(f) /\ e < f)
Ordered(events) == SelectSeq(<<1, 2, 3, 4, 5, 6, 7, 8, 9, 11, 10>>,
                             LAMBDA e : e \in events)
StreamEvents == Normal \cup {5, 6} \cup (IF undoMerge THEN {8, 9} ELSE {})
                       \cup (IF undoNormal THEN {11} ELSE {})
Read(owners, through) ==
    {e \in StreamEvents : EventOwner(e) \in owners /\ Version(e) <= through}
WithoutUndone(events) ==
    events \ ((IF 8 \in events THEN {5} ELSE {})
              \cup (IF 9 \in events THEN {6} ELSE {})
              \cup (IF 11 \in events THEN {3} ELSE {}))

Replay(owner, events, seed, stopEvent) ==
    LET visible == TLCEval(WithoutUndone(events))
        normals == visible \cap Normal
        stops == stopEvent \in normals
        emitted == IF stops THEN {e \in normals : e = stopEvent \/ Before(e, stopEvent)}
                   ELSE normals
        version == IF events = {} THEN seed.cursor
                   ELSE LET ordered == Ordered(events) IN Version(ordered[Len(ordered)])
    IN [owner |-> owner,
        cursor |-> IF stops THEN Version(stopEvent) ELSE version,
        applied |-> seed.applied \o Ordered(emitted),
        deprecated |-> 6 \in visible,
        redirected |-> FALSE]

Empty(owner) == [owner |-> owner, cursor |-> 0, applied |-> <<>>,
                 deprecated |-> FALSE, redirected |-> FALSE]
Cold(owner, cutoff, redirect, stopEvent) ==
    LET raw == TLCEval(Read({owner}, cutoff))
        visible == WithoutUndone(raw)
    IN IF 5 \in visible
       THEN IF redirect
            THEN Replay(B, Read({A, B}, IF cutoff < acquiredAt THEN acquiredAt ELSE cutoff),
                        Empty(B), stopEvent)
            ELSE [owner |-> B, cursor |-> acquiredAt, applied |-> <<>>,
                  deprecated |-> FALSE, redirected |-> TRUE]
       ELSE Replay(owner, raw, Empty(owner), stopEvent)

Warm ==
    LET raw == TLCEval(Read({queried}, at))
        suffix == {e \in raw : Version(e) > cache.cursor}
    IN IF cache.owner # queried \/ cache.cursor > at \/ raw \cap {5, 6} # {}
          \/ (11 \in suffix /\ 3 \notin suffix)
       THEN Cold(queried, at, follow, stop)
       ELSE Replay(queried, suffix, cache, stop)

Init ==
    /\ acquiredAt \in {3, 4}
    /\ undoMerge \in BOOLEAN
    /\ undoNormal \in BOOLEAN
    /\ cacheFrom \in {A, B}
    /\ cacheAt \in 1..5
    /\ queried \in {A, B}
    /\ at \in 1..6
    /\ follow \in BOOLEAN
    /\ stop \in {0, 3, 4, 7, 10}
    \* If a redirect could reach an event ahead of the initial request, use that
    \* effective cutoff when deciding whether the first snapshot was complete.
    /\ LET through == IF cacheFrom = A /\ cacheAt = 3 /\ acquiredAt = 4
                       THEN acquiredAt ELSE cacheAt
       IN stop = 0 \/ Version(stop) > through
    /\ cache = Empty(cacheFrom)
    /\ result = 0
    /\ applied = <<>>
    /\ deprecated = FALSE
    /\ cursor = 0
    /\ redirected = FALSE
    /\ done = FALSE

Save ==
    /\ result = 0
    /\ cache' = Cold(cacheFrom, cacheAt, TRUE, stop)
    /\ result' = -1
    /\ UNCHANGED <<applied, deprecated, cursor, redirected, done>>

Run ==
    /\ result = -1
    /\ LET warm == TLCEval(Warm)
       IN /\ result' = warm.owner
          /\ applied' = warm.applied
          /\ deprecated' = warm.deprecated
          /\ cursor' = warm.cursor
          /\ redirected' = warm.redirected
    /\ done' = TRUE
    /\ UNCHANGED cache

Next ==
    /\ UNCHANGED <<acquiredAt, undoMerge, undoNormal, cacheFrom, cacheAt, queried, at, follow, stop>>
    /\ (Save \/ Run \/ (done /\ UNCHANGED <<cache, result, applied, deprecated, cursor, redirected, done>>))

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
Completes == <>done
MatchesCold ==
    done => LET cold == TLCEval(Cold(queried, at, follow, stop))
            IN /\ result = cold.owner
               /\ applied = cold.applied
               /\ deprecated = cold.deprecated
               /\ cursor = cold.cursor
               /\ redirected = cold.redirected

BindingTypeOK ==
    /\ acquiredAt \in Int
    /\ undoMerge \in BOOLEAN
    /\ undoNormal \in BOOLEAN
    /\ cacheFrom \in Int
    /\ cacheAt \in Int
    /\ queried \in Int
    /\ at \in Int
    /\ follow \in BOOLEAN
    /\ stop \in Int
    /\ result \in Int
    /\ applied \in Seq(Int)
    /\ deprecated \in BOOLEAN
    /\ cursor \in Int
    /\ redirected \in BOOLEAN
    /\ done \in BOOLEAN
====
