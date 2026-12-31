import sys,os,time,pyarrow.dataset as ds,pyarrow.fs as fs,pyarrow.compute as pc,pyarrow.parquet as pq,pyarrow as pa
theme,typ,cols,cl=sys.argv[1],sys.argv[2],sys.argv[3].split(','),sys.argv[4]
s3=fs.S3FileSystem(anonymous=True,region='us-west-2',proxy_options=os.environ.get('HTTPS_PROXY'),request_timeout=90,connect_timeout=30)
d=ds.dataset(f'overturemaps-us-west-2/release/2026-12-16.0/theme={theme}/type={typ}/',filesystem=s3,format='parquet')
b=lambda n:pc.field('bbox',n)
for reg,(w,s,e,n) in dict(pen=(-9.7,35.7,4.5,43.95),can=(-18.4,27.4,-13.2,29.6)).items():
    t=time.time();f=(b('xmax')>w)&(b('xmin')<e)&(b('ymax')>s)&(b('ymin')<n)
    if cl!='-': k,v=cl.split('=');f=f&pc.field(k).isin(v.split('|'))
    T=d.to_table(columns=cols,filter=f);pq.write_table(T,f'/tmp/ov/{typ}-{reg}.parquet');print(typ,reg,T.num_rows,round(time.time()-t),flush=True)
