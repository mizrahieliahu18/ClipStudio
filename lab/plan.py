said=rd('said.txt');E=rd('escribir.md')
end='\n\nTÍTULO DE LA CLASE: Yo para mi querido\n\nTRANSCRIPCIÓN DE LA CLASE:\n'+said+'\n\nEscribe el capítulo completo. Solo el texto.'
ask('gemini-3.8-flash',E+end,'r2-38')
ask('gemini-4-hydrogen',E+end,'r2-4h','medium')
