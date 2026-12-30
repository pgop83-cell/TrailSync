# clase: 0 autopista 1 autovía/nacional 2 primaria 3 secundaria 4 terciaria 5 vecinal 6 calle 7 servicio 8 pista 9 sendero (mismas penalizaciones que router.js)
P={'carretera':[9,3.2,1.5,1,.95,1.15,1.7,4,40,None],'mixta':[14,6,2.4,1.45,1.1,1,1.7,1.9,.85,None],'trail':[22,10,4.2,2.6,1.9,1.3,2.2,1.6,.62,None],'directa':[.55,.65,.85,1,1.15,1.5,2,4,60,None]}
T='''---context:global
assign downhillcost = 0
assign uphillcost = 0
assign downhillcutoff = 0
assign uphillcutoff = 0
assign turnInstructionMode = 0
assign considerTurnRestrictions = false
assign processUnusedTags = true
assign pass1coefficient = %(p1)s
assign pass2coefficient = %(p2)s
assign sendero = %(sen)s
assign legal = %(legal)s

---context:way
assign turncost = 0
assign initialcost = 0
# acceso de una moto: manda la etiqueta más concreta
assign no_moto =
  switch motorcycle= switch motor_vehicle= switch vehicle= access=no
      vehicle=no motor_vehicle=no motorcycle=no
assign restringido =
  switch motorcycle= switch motor_vehicle= switch vehicle= or access=private or access=permit or access=customers or access=delivery or access=military access=agricultural
      or vehicle=private or vehicle=permit or vehicle=military vehicle=agricultural
      or motor_vehicle=private or motor_vehicle=permit motor_vehicle=agricultural
      or motorcycle=private or motorcycle=permit motorcycle=agricultural
assign permitido = or motorcycle=yes|designated|permissive|destination motor_vehicle=yes|designated|permissive|destination
assign suelo = surface=unpaved|gravel|ground|dirt|grass|compacted|sand|fine_gravel|earth|mud|clay|rock|stone|pebblestone
assign tierra = surface=ground|dirt|grass|sand|earth|mud|clay|rock|stone
assign duro = or smoothness=horrible|very_horrible|impassable tracktype=grade5
assign base =
  switch route=ferry 10000
  switch highway= 10000
  switch highway=motorway|motorway_link %(c0)s
  switch highway=trunk|trunk_link %(c1)s
  switch highway=primary|primary_link %(c2)s
  switch highway=secondary|secondary_link %(c3)s
  switch highway=tertiary|tertiary_link switch suelo %(d4)s %(c4)s
  switch highway=unclassified|road switch suelo %(d5)s %(c5)s
  switch highway=residential|living_street switch suelo %(d6)s %(c6)s
  switch highway=service switch service=driveway|parking_aisle|parking %(c6x)s switch suelo %(d7)s %(c7)s
  switch highway=track multiply %(c8)s multiply switch tierra %(t)s 1 switch legal switch permitido 1 2.5 1
  switch and highway=path|bridleway sendero %(c9)s
  10000
assign costfactor
  switch no_moto 10000
  switch restringido switch legal 10000 add 5 multiply base 5
  switch duro multiply base 1.6
  base
assign priorityclassifier = 0
assign isbadoneway = 0
assign isgoodoneway = 0
assign isroundabout = 0
assign islinktype = 0
assign isgoodforcars = 0

assign onewaypenalty =
  switch reversedirection=yes
     switch or oneway=yes|true|1 or junction=roundabout highway=motorway|motorway_link switch oneway=no 0 10000 0
     switch oneway=-1 10000 0

---context:node
assign initialcost =
  switch motorcycle=yes|designated|permissive 0
  switch or motorcycle=no|private or motor_vehicle=no|private access=no|private 1000000
  switch barrier=bollard|block 1000000
  0
'''

import sys
def perfil(n):
    c=P[n];sm={'trail':.9}.get(n,3);m=min([x for x in c if x]+[sm]);f=lambda x:'%.3f'%(x/m)
    d={'c%d'%i:f(x) for i,x in enumerate(c) if x};d['c9']=f(sm);d['c6x']=f(max(c[7],20))
    for i in(4,5,6,7): d['d%d'%i]=f(c[i]*(12 if n=='carretera' else 1))
    d.update(t='1.35' if n=='mixta' else '1',p1='1.5',p2='1',sen='false',legal='false');return T%d
for n in P: open(sys.argv[1]+'/'+n+'.brf','w').write(perfil(n))
