said=rd('said.txt');E=rd('escribir.md');H=rd('hilo.md')
end='\n\nTÍTULO DE LA CLASE: Yo para mi querido\n\nTRANSCRIPCIÓN DE LA CLASE:\n'+said
h=ask('gemini-helium',H+end,'hilo') or ask('gemini-3.8-flash',H+end,'hilo')
W=E+'\n\nEL HILO DEL CAPÍTULO (síguelo; no lo copies ni lo menciones):\n'+(h or '')+end+'\n\nEscribe el capítulo completo. Solo el texto.'
for m in ('gemini-helium','gemini-4-hydrogen'): ask(m,W,'conhilo-'+m)
ask('gemini-3.8-flash',E+end+'\n\nEscribe el capítulo completo. Solo el texto.','directo-gemini-3.8-flash')
