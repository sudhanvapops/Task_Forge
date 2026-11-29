### Check and  constraints

Every time you add a enum
you also need to add a migartion to add a check to it to pass that type

every INSERT of that value fails at runtime. 
When you change one side, you must change the other.


### FK and Delete

PK gets indexed
FK table wont
so the join oeration are slow
manually have to add


### Index and Composite Index

in small tables even though the index exists it use seq scan
cause its faster

PRIMARY KEY and UNIQUE create an index for you. 
A FOREIGN KEY column does not 


### EXPLAIN and EXPAIN ANALYZE

EXPLAIN displays the query planner's estimated execution plan without running the query,
USE: 
    Inspecting which indexes or joins the planner intends to use

whereas EXPLAIN ANALYZE actually executes the query 
and compares those estimates against real runtime metrics.
USE:
    Debugging slow queries and spotting bad planner estimates

