a,b=rd('said.txt').split('\n@@\n');E=rd('escribir.md');T='\n\nTÍTULO DE LA CLASE: Yo para mi querido\n\nTRANSCRIPCIÓN DE LA CLASE:\n'
L='\n\nLARGO: el Rab habló %d palabras y tu texto debe tener entre %d y %d. Si te queda más corto es que resumiste: dale a cada relato sus momentos y a cada idea su preparación y su porqué, con lo que dijo el Rab y sin repetir. Solo el texto.'
n=len((a+b).split())
ask('gemini-4-hydrogen',E+T+a+' '+b+'\n\nEscribe el capítulo completo.'+L%(n,int(n*.8),n),'r3-entero','medium')
na,nb=len(a.split()),len(b.split())
x=ask('gemini-4-hydrogen',E+T+a+'\n[AQUÍ EMPIEZA LA SEGUNDA PARTE]\n'+b+'\n\nEscribe ahora SOLO lo que corresponde a la primera parte. No cierres el capítulo: termina dejando la duda que lleva a lo que sigue.'+L%(na,int(na*.8),na),'r3-mitad1','medium')
if x: ask('gemini-4-hydrogen',E+T+a+'\n[AQUÍ EMPIEZA LA SEGUNDA PARTE]\n'+b+'\n\nLA PRIMERA PARTE YA ESTÁ ESCRITA:\n'+x+'\n\nEscribe ahora SOLO lo que corresponde a la segunda parte, hasta el final. Empieza con un subtítulo, continúa la voz y no repitas lo ya contado.'+L%(nb,int(nb*.8),nb),'r3-mitad2','medium')
