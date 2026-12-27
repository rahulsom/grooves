---- MODULE ImportedMergeReplay ----
EXTENDS Integers, Sequences, TLC

\* The target's three inbound markers come from separate streams. Each import
\* can revert an earlier inbound marker. A target revert can disable the last
\* import and thereby restore one of the earlier ones. A payload revert can
\* outlive the merge that imported its target.
VARIABLES through, targets, offsets, undo, revertImported, reached, eligible,
          inspected, applied, deprecated, cursor, done

vars == <<through, targets, offsets, undo, revertImported, reached, eligible,
          inspected, applied, deprecated, cursor, done>>
Links == 1..3
Marker(link) == 4 * link
Payload(link) == Marker(link) - 2
Revert(link) == Marker(link) - 1
Converse(link) == 18 + link
PayloadUndo == 14
TailUndo == 17
TargetEvents == {1, 5, 9, 13} \cup {Marker(m) : m \in Links}
Position(event) ==
    CASE event \in {Payload(m) : m \in Links} ->
             event + offsets[(event + 2) \div 4] - 1
      [] event \in {Revert(m) : m \in Links} ->
             event + offsets[(event + 1) \div 4]
      [] event \in {Converse(m) : m \in Links} ->
             Marker(event - 18) - 1 + 2 * offsets[event - 18]
      [] OTHER -> event

ReadTarget == {event \in TargetEvents : Position(event) <= through}
              \cup (IF through >= PayloadUndo /\ revertImported # 0 THEN {PayloadUndo} ELSE {})
              \cup (IF through = TailUndo /\ undo THEN {TailUndo} ELSE {})
ReadImports(links) ==
    UNION {({Payload(m), Converse(m)} \cup (IF targets[m] = 0 THEN {} ELSE {Revert(m)}))
           : m \in links}
VisibleLinks == {m \in Links : Marker(m) \in ReadTarget}
Reverts(events) ==
    {Marker(targets[m]) : m \in {i \in Links : Revert(i) \in events}}
    \cup (IF TailUndo \in events THEN {Marker(3)} ELSE {})
Surviving(links) ==
    LET events == TLCEval(ReadTarget \cup ReadImports(links))
        reverted == TLCEval(Reverts(events))
    IN {m \in VisibleLinks : Marker(m) \notin reverted}

\* Independent oracle. Decide the fate of later links first, then use only
\* the reverts they actually contribute when deciding an earlier link.
RECURSIVE Kept(_)
Kept(link) ==
    /\ link \in VisibleLinks
    /\ ~(link = 3 /\ TailUndo \in ReadTarget)
    /\ \A later \in (link + 1)..3 : targets[later] # link \/ ~Kept(later)

\* Offsets place imports before their own marker without changing the
\* relative order of the normal events in this bounded history.
Applied(links) ==
    LET normal == (ReadTarget \cap {1, 5, 9, 13}) \cup {Payload(m) : m \in links}
    IN SelectSeq(<<1, 2, 5, 6, 9, 10, 13>>,
                 LAMBDA e : e \in normal /\ (PayloadUndo \notin ReadTarget \/ e # Payload(revertImported)))
Deprecated(links) == SelectSeq(<<4, 8, 12>>, LAMBDA e : (e \div 4) \in links)
Cursor == CHOOSE p \in ReadTarget : \A e \in ReadTarget : e <= p

Init ==
    /\ through \in {1, 4, 8, 12, 13, PayloadUndo, TailUndo}
    /\ targets \in {<<0, a, b>> : a \in 0..1, b \in 0..2}
    /\ offsets \in {<<a, b, c>> : a, b, c \in 0..1}
    /\ undo \in BOOLEAN
    /\ revertImported \in 0..3
    /\ reached = {}
    /\ eligible = {}
    /\ inspected = {}
    /\ applied = <<>>
    /\ deprecated = <<>>
    /\ cursor = 0
    /\ done = FALSE

LookupNeeded == PayloadUndo \in ReadTarget /\ revertImported \notin (eligible \cup inspected)

Lookup ==
    /\ \E m \in VisibleLinks \ inspected : inspected' = inspected \cup {m}
    /\ UNCHANGED <<reached, eligible, applied, deprecated, cursor, done>>

Resolve ==
    /\ UNCHANGED inspected
    /\ LET surviving == TLCEval(Surviving(eligible))
           nextEligible == reached \cap surviving
           pending == surviving \ reached
       IN CASE nextEligible # eligible ->
                  /\ eligible' = nextEligible
                  /\ UNCHANGED <<reached, applied, deprecated, cursor, done>>
            [] nextEligible = eligible /\ pending # {} ->
                  LET next == CHOOSE m \in pending : \A n \in pending : m <= n
                  IN /\ reached' = reached \cup {next}
                     /\ eligible' = reached'
                     /\ UNCHANGED <<applied, deprecated, cursor, done>>
            [] OTHER ->
                  /\ applied' = Applied(nextEligible)
                  /\ deprecated' = Deprecated(nextEligible)
                  /\ cursor' = Cursor
                  /\ done' = TRUE
                  /\ UNCHANGED <<reached, eligible>>

Next ==
    /\ UNCHANGED <<through, targets, offsets, undo, revertImported>>
    /\ IF done THEN UNCHANGED <<reached, eligible, inspected, applied, deprecated, cursor, done>>
       ELSE IF LookupNeeded THEN Lookup ELSE Resolve

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
ReplayCompletes == <>done
ValidatedTarget == done /\ PayloadUndo \in ReadTarget => revertImported \in eligible \cup inspected

MatchesHistory ==
    done => LET expected == {m \in Links : Kept(m)}
            IN /\ applied = Applied(expected)
               /\ deprecated = Deprecated(expected)
               /\ cursor = Cursor

BindingTypeOK ==
    /\ through \in Int
    /\ targets \in Seq(Int)
    /\ offsets \in Seq(Int)
    /\ undo \in BOOLEAN
    /\ revertImported \in Int
    /\ applied \in Seq(Int)
    /\ deprecated \in Seq(Int)
    /\ cursor \in Int
    /\ done \in BOOLEAN
====
