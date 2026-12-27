---- MODULE ReactiveReplay ----
EXTENDS Integers

\* The provider either subscribes and completes, or cooperates with cancel.
\* A subscription may arrive late, after the query has abandoned its load.
\* "emit" and "finish" linearize the decision to deliver a signal. A signal
\* already in flight may race with cancellation.
VARIABLES scenario, phase, demand, stopped, upstream, loads, values,
          terminal, cancelledUpstream, done

vars == <<scenario, phase, demand, stopped, upstream, loads, values,
          terminal, cancelledUpstream, done>>
\* 1 success/repeated demand, 2 failure, 3 invalid initial demand,
\* 4 immediate cancel, 5 cancel before provider subscribes,
\* 6 invalid demand before provider subscribes, 7 completion racing cancel,
\* 8 reentrant cancel from onNext.
Init ==
    /\ scenario \in 1..8
    /\ phase = "onSubscribe"
    /\ demand = 0
    /\ stopped = FALSE
    /\ upstream = "absent"
    /\ loads = 0
    /\ values = 0
    /\ terminal = 0
    /\ cancelledUpstream = FALSE
    /\ done = FALSE

OnSubscribe ==
    /\ phase = "onSubscribe"
    /\ phase' = "start"
    /\ demand' = IF scenario = 3 THEN -1 ELSE IF scenario = 4 THEN 0 ELSE 1
    /\ stopped' = (scenario = 4)
    /\ UNCHANGED <<upstream, loads, values, terminal, cancelledUpstream, done>>

Start ==
    /\ phase = "start"
    /\ phase' = IF demand = 1 THEN "load" ELSE "finish"
    /\ upstream' = IF demand = 1 THEN "pending" ELSE upstream
    /\ loads' = IF demand = 1 THEN 1 ELSE 0
    /\ UNCHANGED <<demand, stopped, values, terminal, cancelledUpstream, done>>

Abort ==
    /\ ~stopped /\ demand = 1
    /\ CASE scenario \in {5, 6} -> upstream = "pending"
         [] scenario = 7 -> phase \in {"load", "ready", "emit", "finish"} /\ upstream # "pending"
         [] scenario = 8 -> phase = "finish" /\ values = 1
         [] OTHER -> FALSE
    /\ demand' = IF scenario = 6 THEN -1 ELSE demand
    /\ stopped' = (scenario # 6)
    /\ cancelledUpstream' = (cancelledUpstream \/ upstream \in {"attached", "completed"})
    /\ UNCHANGED <<phase, upstream, loads, values, terminal, done>>

Attach ==
    /\ upstream = "pending"
    /\ scenario \in {5, 6} => stopped \/ demand = -1
    /\ upstream' = IF stopped \/ demand = -1 THEN "released" ELSE "attached"
    /\ cancelledUpstream' = (stopped \/ demand = -1)
    /\ UNCHANGED <<phase, demand, stopped, loads, values, terminal, done>>

ProviderEnds ==
    /\ phase = "load"
    /\ upstream = "attached"
    /\ ~stopped /\ demand = 1
    /\ phase' = IF scenario = 2 THEN "error" ELSE "ready"
    /\ upstream' = "completed"
    /\ UNCHANGED <<demand, stopped, loads, values, terminal, cancelledUpstream, done>>

Collect ==
    /\ phase \in {"ready", "error"}
    /\ phase' = IF phase = "error" THEN "failed" ELSE "emit"
    /\ upstream' = "released"
    /\ cancelledUpstream' = (cancelledUpstream \/ phase = "error")
    /\ UNCHANGED <<demand, stopped, loads, values, terminal, done>>

LoadAbandoned ==
    /\ phase = "load"
    /\ stopped \/ demand = -1
    /\ phase' = "finish"
    /\ upstream' = IF upstream = "attached" THEN "released" ELSE upstream
    /\ UNCHANGED <<demand, stopped, loads, values, terminal, cancelledUpstream, done>>

Emit ==
    /\ phase = "emit"
    /\ phase' = "finish"
    /\ values' = IF stopped \/ demand = -1 THEN 0 ELSE 1
    /\ UNCHANGED <<demand, stopped, upstream, loads, terminal, cancelledUpstream, done>>

Finish ==
    /\ phase \in {"failed", "finish"}
    /\ scenario = 8 => stopped
    /\ phase' = "finished"
    /\ terminal' = CASE stopped -> 0
                     [] demand = -1 -> 2
                     [] phase = "failed" -> 3
                     [] OTHER -> 1
    /\ UNCHANGED <<demand, stopped, upstream, loads, values, cancelledUpstream, done>>

Done ==
    /\ phase = "finished"
    /\ upstream \in {"absent", "released"}
    /\ done' = TRUE
    /\ UNCHANGED <<phase, demand, stopped, upstream, loads, values, terminal, cancelledUpstream>>

Next ==
    /\ UNCHANGED scenario
    /\ (OnSubscribe \/ Start \/ Abort \/ Attach \/ ProviderEnds \/ Collect \/ LoadAbandoned \/ Emit \/ Finish \/ Done)

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
Completes == <>done
SignalsRespectDemand ==
    /\ values \in 0..1
    /\ values = 1 => loads = 1 /\ demand = 1
    /\ terminal = 1 => values = 1
    /\ terminal # 0 => phase = "finished"
    /\ scenario \in {3, 4} => loads = 0
CancelledLoadReleased ==
    done /\ (stopped \/ demand = -1) =>
        /\ upstream # "attached"
        /\ scenario \in {5, 6} => cancelledUpstream

BindingTypeOK ==
    /\ scenario \in Int
    /\ loads \in Int
    /\ values \in Int
    /\ terminal \in Int
    /\ cancelledUpstream \in BOOLEAN
    /\ done \in BOOLEAN
====
