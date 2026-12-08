"""Generate deterministic synthetic customer input, never live identities."""
import argparse, csv, sys
parser=argparse.ArgumentParser()
parser.add_argument("--count",type=int,default=1000)
args=parser.parse_args()
if not 1<=args.count<=10000: parser.error("count must be 1–10000")
writer=csv.writer(sys.stdout)
writer.writerow(["externalId","name","status"])
for i in range(1,args.count+1):
    writer.writerow([f"SYN-{i:06d}",f"Synthetic Customer {i}","ACTIVE" if i%3==0 else "PENDING_KYC"])
