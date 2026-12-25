package br.ufmt.periscope.importer;

import java.lang.annotation.Annotation;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PatentImporterFactory {
		
	private Map<String,Class<? extends PatentImporter>> implementations = new HashMap<String, Class<? extends PatentImporter>>();
	private @Inject @Any Instance<PatentImporter> patentImporterInstance;
	
	@PostConstruct
	public void init(){		
		Iterator<PatentImporter> iterator = patentImporterInstance.iterator();
		while(iterator.hasNext()){
			PatentImporter pi = iterator.next();
			//Tem decorator ?
			if(pi.getClass().getSuperclass() == Object.class){
				implementations.put(pi.provider(), pi.getClass());
			}else{
				implementations.put(pi.provider(), (Class<? extends PatentImporter>) pi.getClass().getGenericSuperclass());
			}			
		}
	}	
	
	public PatentImporter getImporter(String origin){
		if(implementations.containsKey(origin)){
			return patentImporterInstance.select(implementations.get(origin), new Annotation[]{}).get();			
		}
		throw new NoClassDefFoundError("Ainda não foi implementado importador para arquivos provenientes do "+origin);		
	}
}
