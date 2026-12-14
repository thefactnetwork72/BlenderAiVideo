# Oracle Cloud Always Free deployment

This deploys the existing BlenderAiVideo FastAPI + Blender worker to an **Oracle Cloud Infrastructure Ampere A1 Always Free** Ubuntu ARM64 VM. It does not create an Oracle account or VM for you; those actions require your own Oracle login and explicit account-side setup.

## Free-tier guardrails

- Select **VM.Standard.A1.Flex** and allocate no more than **2 OCPUs and 12 GB RAM total** across all Ampere A1 VMs in the tenancy.
- Keep the boot volume and any extra volumes within the current Always Free storage allowance.
- Do not select paid shapes, paid boot volumes, paid load balancers, or resources marked as chargeable.
- Do not upgrade the tenancy to Pay As You Go just to solve capacity errors.
- Oracle's current documentation lists 1,500 OCPU-hours and 9,000 GB-hours monthly for A1 Always Free (equivalent to 2 OCPUs and 12 GB continuously). Confirm the current quota and the **Always Free-eligible** label in your own Console before creating resources.
- Always Free capacity is not guaranteed. An "out of host capacity" error means wait or try another availability domain in your home region.
- Oracle may reclaim idle Always Free compute instances under its published idle-resource policy. This is a best-effort personal render server, not a guaranteed production service.

Official references:
- [Always Free resources and limits](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm)
- [Oracle Cloud Free Tier](https://www.oracle.com/cloud/free/)
- [Create an Ampere A1 instance](https://docs.oracle.com/en-us/iaas/Content/Compute/Tasks/launchinginstance.htm)

## 1. Create the Oracle VM

1. Sign up or sign in at [Oracle Cloud Free Tier](https://www.oracle.com/cloud/free/). Oracle requires its own account verification; this repository cannot create the account for you.
2. In the OCI Console, choose your **home region** and create a Compute instance.
3. Image: **Canonical Ubuntu 24.04 ARM64 / aarch64** (not x86).
4. Shape: **VM.Standard.A1.Flex**. Set OCPUs to **2** and memory to **12 GB** or less. Confirm the Console labels the selected resources Always Free before clicking Create.
5. Use an SSH key you control. Save the private key securely; never put it in this repository or the Android app.
6. Assign a public IPv4 address. Create or use a VCN subnet with an Internet Gateway and route to the Internet.
7. In the subnet Security List or the instance Network Security Group, allow inbound TCP ports **22**, **80**, and **443**. Do not expose port 8080.
8. Reserve/record the public IP. If the A1 shape reports out of capacity, do not switch to a paid shape; retry later or another availability domain in the home region.

## 2. Add a domain for HTTPS

Create a DNS **A record** such as `render.example.com` pointing to the VM's public IPv4 address. Wait for DNS to resolve. The deployment uses Caddy to request and renew a free TLS certificate automatically. A public domain is needed for the app's HTTPS-only connection.

## 3. Deploy the Blender API

SSH into the Ubuntu VM and run:

```bash
sudo apt-get update
sudo apt-get install -y git
git clone https://github.com/thefactnetwork72/BlenderAiVideo.git
cd BlenderAiVideo
sudo bash backend/deploy_oracle.sh
```

Enter the DNS name and a contact email when prompted. The script installs Docker, builds the ARM64 Blender image, creates a random API key, starts FastAPI and Caddy, and prints the key once. Save that key privately.

Check:

```bash
curl https://render.example.com/health
```

The response should contain `"ok": true` and `"blender_available": true`. The app API is protected by the generated key.

## 4. Connect Android

In BlenderAiVideo:
1. Generate the story scenes.
2. In **Oracle Cloud Always Free Blender Render**, enter `https://render.example.com`.
3. Paste the generated API key.
4. Tap **Render with Online Blender** and choose where to save the MP4.

The app submits the 720×1280 / 30 fps / 30-second plan, polls the job, then downloads the MP4.

## Performance and limitations

- The free A1 VM has CPU, not an NVIDIA GPU. Expect CPU rendering to be substantially slower than a GPU farm; a 900-frame video can take hours and may hit timeouts or resource limits.
- The worker caps Blender at two render threads and allows up to six hours for a job. Android must remain connected to the server while it polls/downloads; keep the app from being battery-optimized during a long render.
- The initial renderer uses procedural primitive characters, environments and props. It is not photorealistic and does not download external assets.
- Keep the VM and storage within Always Free quotas. The app does not provision resources, upgrade your account, or purchase anything.
- Back up finished MP4s and important job data elsewhere; this VM is not a guaranteed permanent storage service.

## Troubleshooting

```bash
cd /opt/BlenderAiVideo/backend
docker compose ps
docker compose logs --tail=200 render-api
docker compose logs --tail=100 caddy
```

If HTTPS does not activate, verify DNS points to the VM and inbound TCP 80/443 are open in both OCI network rules and the Ubuntu firewall.
